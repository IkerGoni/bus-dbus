package eus.busdonostia.app.engine

import eus.busdonostia.app.BusDonostiaApp
import android.app.ForegroundServiceStartNotAllowedException
import android.app.NotificationManager
import android.app.Service
import android.content.ComponentName
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.ServiceInfo
import androidx.room.Room
import androidx.room.withTransaction
import androidx.test.core.app.ApplicationProvider
import eus.busdonostia.app.data.db.AppDatabase
import eus.busdonostia.app.data.db.toDomain
import eus.busdonostia.app.data.db.toEntity
import eus.busdonostia.app.data.live.StopFeeds
import eus.busdonostia.app.domain.AlertMode
import eus.busdonostia.app.domain.AlertRule
import eus.busdonostia.app.domain.AlertsConfig
import eus.busdonostia.app.domain.Arrival
import eus.busdonostia.app.domain.ArrivalSource
import eus.busdonostia.app.domain.EngineAction
import eus.busdonostia.app.domain.Firing
import eus.busdonostia.app.domain.FreshnessConfig
import eus.busdonostia.app.domain.PollingConfig
import eus.busdonostia.app.domain.StopFeed
import eus.busdonostia.app.domain.StopFeedStatus
import eus.busdonostia.app.domain.resumeAfterStop
import eus.busdonostia.app.ui.alerts.restoreDeletedAlert
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AlertEngineResilienceTest {
    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private var now = 1_763_881_200_000L

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        AlertMonitorService.unnotifiedAlerts.clear()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        AlertMonitorService.unnotifiedAlerts.clear()
        db.close()
    }

    private fun rule(
        id: String = "r1",
        stopId: String = "340",
        lineId: String = "5",
        destination: String? = null,
        minutesAhead: Int = 5,
        active: Boolean = true,
        createdAtMs: Long = now - 60_000L,
        mode: AlertMode = AlertMode.NOTIFICATION,
    ) = AlertRule(
        id = id,
        stopId = stopId,
        stopName = "Pío Baroja 10",
        lineId = lineId,
        destination = destination,
        minutesAhead = minutesAhead,
        active = active,
        createdAtMs = createdAtMs,
        mode = mode,
    )

    private fun liveFeed(fetchedAtMs: Long, vararg arrivals: Arrival): StopFeeds {
        val feed = StopFeed(StopFeedStatus.OK, arrivals.toList(), null, fetchedAtMs)
        return StopFeeds(latest = feed, lastValid = feed, history = listOf(feed))
    }

    private fun arrival(
        lineId: String = "5",
        minutes: Int = 4,
        destination: String = "Amara",
        fetchedAtMs: Long = now,
    ) = Arrival(
        lineId = lineId,
        internalLineId = lineId,
        destination = destination,
        minutesAtFetch = minutes,
        clockTime = null,
        source = ArrivalSource.LIVE,
        fetchedAtMs = fetchedAtMs,
        colorArgb = null,
    )

    private suspend fun consumeIfUnchanged(
        expected: AlertRule,
        canNotifyNow: () -> Boolean,
        publish: () -> Unit,
    ): ConsumeOutcome = db.withTransaction {
        val dao = db.alerts()
        if (dao.findById(expected.id)?.toDomain() != expected) {
            return@withTransaction ConsumeOutcome.MUTATED
        }
        if (!canNotifyNow()) {
            return@withTransaction ConsumeOutcome.CHANNEL_BLOCKED
        }
        val published = try {
            publish()
            true
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            false
        }
        if (!published) {
            return@withTransaction ConsumeOutcome.PUBLISH_FAILED
        }
        dao.delete(expected.id)
        ConsumeOutcome.CONSUMED
    }

    // --- Carreras durante fetch y commit atómico ---

    @Test
    fun `regla editada durante fetch no se dispara ni borra la nueva regla y se reevalua limpia`() = runTest {
        val original = rule(id = "a", minutesAhead = 5, createdAtMs = now - 10_000L)
        val edited = original.copy(minutesAhead = 2, createdAtMs = now)
        db.alerts().insert(original.toEntity())

        val feeds = mutableMapOf<String, StopFeeds>()
        val notified = mutableListOf<Firing>()
        val registry = UnnotifiedAlertRegistry()
        var fetchCalls = 0

        val runner = AlertTickRunner(
            readRules = { db.alerts().getAll().map { it.toDomain() } },
            consumeIfUnchanged = ::consumeIfUnchanged,
            readFeeds = { feeds.toMap() },
            fetchStops = { stops ->
                fetchCalls++
                // El usuario edita la regla mientras la consulta HTTP está en vuelo.
                db.alerts().update(edited.toEntity())
                stops.forEach { stopId -> feeds[stopId] = liveFeed(now, arrival(lineId = "5", minutes = 4, fetchedAtMs = now)) }
            },
            alertsConfig = { AlertsConfig() },
            pollingConfig = { PollingConfig() },
            freshnessConfig = { FreshnessConfig() },
            nowMs = { now },
            canNotifyAlert = { true },
            canNotifyWatchExpired = { true },
            onNotifyArrival = { f, _, _ -> notified += f },
            onNotifyWatchExpired = { _, _ -> },
            onUpdateMonitoring = { _, _ -> },
            unnotified = registry,
        )

        val tick1 = runner.executeTick(baseMs = 30_000L, troubleSinceMs = null)
        assertTrue("La regla editada durante fetch no debe dispararse", notified.isEmpty())
        assertEquals(edited, db.alerts().findById("a")?.toDomain())
        assertEquals(EngineAction.CONTINUE, tick1.action)
        assertTrue("Debe pedir reevaluación inmediata con el nuevo estado", tick1.immediateNextTick)
        assertEquals(1, fetchCalls)

        // Vuelta inmediata: reutiliza el feed recién traído sin repetir HTTP y evalúa minutesAhead = 2 (4 > 2 -> sigue vigilando).
        val tick2 = runner.executeTick(baseMs = 30_000L, troubleSinceMs = tick1.troubleSinceMs)
        assertTrue(notified.isEmpty())
        assertEquals(edited, db.alerts().findById("a")?.toDomain())
        assertEquals(EngineAction.CONTINUE, tick2.action)
        assertFalse(tick2.immediateNextTick)
        assertEquals("No debe martillear la red en la vuelta inmediata", 1, fetchCalls)
    }

    @Test
    fun `regla pausada durante fetch no se dispara ni se borra y para limpio`() = runTest {
        val activeRule = rule(id = "a", minutesAhead = 5, active = true)
        val pausedRule = activeRule.copy(active = false)
        db.alerts().insert(activeRule.toEntity())

        val feeds = mutableMapOf<String, StopFeeds>()
        val notified = mutableListOf<Firing>()
        val runner = AlertTickRunner(
            readRules = { db.alerts().getAll().map { it.toDomain() } },
            consumeIfUnchanged = ::consumeIfUnchanged,
            readFeeds = { feeds.toMap() },
            fetchStops = { stops ->
                db.alerts().update(pausedRule.toEntity())
                stops.forEach { stopId -> feeds[stopId] = liveFeed(now, arrival(lineId = "5", minutes = 3, fetchedAtMs = now)) }
            },
            alertsConfig = { AlertsConfig() },
            pollingConfig = { PollingConfig() },
            freshnessConfig = { FreshnessConfig() },
            nowMs = { now },
            canNotifyAlert = { true },
            canNotifyWatchExpired = { true },
            onNotifyArrival = { f, _, _ -> notified += f },
            onNotifyWatchExpired = { _, _ -> },
            onUpdateMonitoring = { _, _ -> },
            unnotified = UnnotifiedAlertRegistry(),
        )

        val tick = runner.executeTick(baseMs = 30_000L, troubleSinceMs = null)
        assertTrue(notified.isEmpty())
        assertEquals(pausedRule, db.alerts().findById("a")?.toDomain())
        assertEquals(EngineAction.STOP_IDLE, tick.action)
    }

    @Test
    fun `regla borrada durante fetch no notifica y para limpio`() = runTest {
        val original = rule(id = "a", minutesAhead = 5)
        db.alerts().insert(original.toEntity())

        val feeds = mutableMapOf<String, StopFeeds>()
        val notified = mutableListOf<Firing>()
        val runner = AlertTickRunner(
            readRules = { db.alerts().getAll().map { it.toDomain() } },
            consumeIfUnchanged = ::consumeIfUnchanged,
            readFeeds = { feeds.toMap() },
            fetchStops = { stops ->
                db.alerts().delete("a")
                stops.forEach { stopId -> feeds[stopId] = liveFeed(now, arrival(lineId = "5", minutes = 3, fetchedAtMs = now)) }
            },
            alertsConfig = { AlertsConfig() },
            pollingConfig = { PollingConfig() },
            freshnessConfig = { FreshnessConfig() },
            nowMs = { now },
            canNotifyAlert = { true },
            canNotifyWatchExpired = { true },
            onNotifyArrival = { f, _, _ -> notified += f },
            onNotifyWatchExpired = { _, _ -> },
            onUpdateMonitoring = { _, _ -> },
            unnotified = UnnotifiedAlertRegistry(),
        )

        val tick = runner.executeTick(baseMs = 30_000L, troubleSinceMs = null)
        assertTrue(notified.isEmpty())
        assertNull(db.alerts().findById("a"))
        assertEquals(EngineAction.STOP_IDLE, tick.action)
    }

    @Test
    fun `regla reemplazada por dedup de parada y linea durante fetch no borra la nueva`() = runTest {
        val oldRule = rule(id = "old", stopId = "340", lineId = "5", minutesAhead = 5, createdAtMs = now - 5_000L)
        val newRule = rule(id = "new", stopId = "340", lineId = "5", minutesAhead = 2, createdAtMs = now)
        db.alerts().insert(oldRule.toEntity())

        val feeds = mutableMapOf<String, StopFeeds>()
        val notified = mutableListOf<Firing>()
        val runner = AlertTickRunner(
            readRules = { db.alerts().getAll().map { it.toDomain() } },
            consumeIfUnchanged = ::consumeIfUnchanged,
            readFeeds = { feeds.toMap() },
            fetchStops = { stops ->
                db.withTransaction {
                    db.alerts().delete(oldRule.id)
                    db.alerts().insert(newRule.toEntity())
                }
                stops.forEach { stopId -> feeds[stopId] = liveFeed(now, arrival(lineId = "5", minutes = 4, fetchedAtMs = now)) }
            },
            alertsConfig = { AlertsConfig() },
            pollingConfig = { PollingConfig() },
            freshnessConfig = { FreshnessConfig() },
            nowMs = { now },
            canNotifyAlert = { true },
            canNotifyWatchExpired = { true },
            onNotifyArrival = { f, _, _ -> notified += f },
            onNotifyWatchExpired = { _, _ -> },
            onUpdateMonitoring = { _, _ -> },
            unnotified = UnnotifiedAlertRegistry(),
        )

        val tick1 = runner.executeTick(baseMs = 30_000L, troubleSinceMs = null)
        assertTrue(notified.isEmpty())
        assertNull(db.alerts().findById("old"))
        assertEquals(newRule, db.alerts().findById("new")?.toDomain())
        assertEquals(EngineAction.CONTINUE, tick1.action)
        assertTrue(tick1.immediateNextTick)
    }

    @Test
    fun `borrar y deshacer durante fetch sobre Room real asigna nuevo id, conserva createdAtMs y no dispara ni borra`() = runTest {
        val original = rule(
            id = "a",
            stopId = "340",
            lineId = "5",
            destination = "Amara",
            minutesAhead = 5,
            createdAtMs = now - 10_000L,
            mode = AlertMode.ALARM,
        )
        db.alerts().insert(original.toEntity())

        var restored: AlertRule? = null
        val feeds = mutableMapOf<String, StopFeeds>()
        val notified = mutableListOf<Firing>()
        var fetchCalls = 0

        val runner = AlertTickRunner(
            readRules = { db.alerts().getAll().map { it.toDomain() } },
            consumeIfUnchanged = ::consumeIfUnchanged,
            readFeeds = { feeds.toMap() },
            fetchStops = { stops ->
                fetchCalls++
                // Borrar + Deshacer sobre DAO/Room real sin ninguna emisión intermedia observada.
                db.alerts().delete(original.id)
                restored = db.restoreDeletedAlert(original)
                stops.forEach { stopId -> feeds[stopId] = liveFeed(now, arrival(lineId = "5", minutes = 3, fetchedAtMs = now)) }
            },
            alertsConfig = { AlertsConfig() },
            pollingConfig = { PollingConfig() },
            freshnessConfig = { FreshnessConfig() },
            nowMs = { now },
            canNotifyAlert = { true },
            canNotifyWatchExpired = { true },
            onNotifyArrival = { f, _, _ -> notified += f },
            onNotifyWatchExpired = { _, _ -> },
            onUpdateMonitoring = { _, _ -> },
            unnotified = UnnotifiedAlertRegistry(),
        )

        val tick1 = runner.executeTick(baseMs = 30_000L, troubleSinceMs = null)
        val restoredRule = checkNotNull(restored)
        assertNotEquals("Al restaurar debe asignarse un id de instancia nuevo", original.id, restoredRule.id)
        assertEquals("Debe conservarse intacto createdAtMs (TTL/maxWatchHours)", original.createdAtMs, restoredRule.createdAtMs)
        assertEquals(original, restoredRule.copy(id = original.id))
        assertTrue("El tick en vuelo no debe disparar la regla restaurada", notified.isEmpty())
        assertNull(db.alerts().findById(original.id))
        assertEquals(restoredRule, db.alerts().findById(restoredRule.id)?.toDomain())
        assertEquals(EngineAction.CONTINUE, tick1.action)
        assertTrue(tick1.immediateNextTick)
        assertEquals(1, fetchCalls)

        // En la vuelta limpia siguiente, evalúa la nueva instancia con el feed ya disponible sin repetir HTTP.
        val tick2 = runner.executeTick(baseMs = 30_000L, troubleSinceMs = tick1.troubleSinceMs)
        assertEquals(listOf(restoredRule.id), notified.map { it.rule.id })
        assertNull(db.alerts().findById(restoredRule.id))
        assertEquals(EngineAction.STOP_IDLE, tick2.action)
        assertEquals(1, fetchCalls)
    }

    @Test
    fun `borrar y deshacer justo antes del commit atomico no borra ni notifica la regla restaurada`() = runTest {
        val original = rule(id = "a", minutesAhead = 5, createdAtMs = now - 10_000L)
        db.alerts().insert(original.toEntity())

        var restored: AlertRule? = null
        val feeds = mutableMapOf("340" to liveFeed(now, arrival(lineId = "5", minutes = 3, fetchedAtMs = now)))
        val notified = mutableListOf<Firing>()

        val runner = AlertTickRunner(
            readRules = { db.alerts().getAll().map { it.toDomain() } },
            consumeIfUnchanged = { expected, canNotifyNow, publish ->
                // Borrar + Deshacer sobre Room real justo antes de entrar en la transacción de consumo.
                db.alerts().delete(original.id)
                restored = db.restoreDeletedAlert(original)
                consumeIfUnchanged(expected, canNotifyNow, publish)
            },
            readFeeds = { feeds.toMap() },
            fetchStops = { },
            alertsConfig = { AlertsConfig() },
            pollingConfig = { PollingConfig() },
            freshnessConfig = { FreshnessConfig() },
            nowMs = { now },
            canNotifyAlert = { true },
            canNotifyWatchExpired = { true },
            onNotifyArrival = { f, _, _ -> notified += f },
            onNotifyWatchExpired = { _, _ -> },
            onUpdateMonitoring = { _, _ -> },
            unnotified = UnnotifiedAlertRegistry(),
        )

        val tick = runner.executeTick(baseMs = 30_000L, troubleSinceMs = null)
        val restoredRule = checkNotNull(restored)
        assertNotEquals(original.id, restoredRule.id)
        assertEquals(original.createdAtMs, restoredRule.createdAtMs)
        assertTrue("No debe notificar el snapshot anterior tras borrar+Deshacer", notified.isEmpty())
        assertEquals(restoredRule, db.alerts().findById(restoredRule.id)?.toDomain())
        assertEquals(EngineAction.STOP_IDLE, tick.action)
    }

    @Test
    fun `restoreDeletedAlert respeta dedup de parada y linea y no sobrescribe aviso concurrente`() = runTest {
        val original = rule(id = "a", stopId = "340", lineId = "5", minutesAhead = 5, createdAtMs = now - 20_000L)
        val concurrent = rule(id = "b", stopId = "340", lineId = "5", minutesAhead = 2, createdAtMs = now)
        db.alerts().insert(original.toEntity())
        db.alerts().delete(original.id)

        // Si entretanto se creó otro aviso para la misma (parada, línea), restaurar no lo sobrescribe.
        db.alerts().insert(concurrent.toEntity())
        assertNull(db.restoreDeletedAlert(original))
        assertEquals(listOf(concurrent), db.alerts().getAll().map { it.toDomain() })

        // Sin conflicto: incluso si el generador colisiona con rule.id, resuelve un id distinto y preserva createdAtMs.
        db.alerts().delete(concurrent.id)
        val restored = checkNotNull(db.restoreDeletedAlert(original, newId = { original.id }))
        assertNotEquals(original.id, restored.id)
        assertEquals(original.createdAtMs, restored.createdAtMs)
        assertEquals(listOf(restored), db.alerts().getAll().map { it.toDomain() })

        // Un segundo Deshacer sobre el mismo borrado no duplica ni falla.
        assertNull(db.restoreDeletedAlert(original))
        assertEquals(listOf(restored), db.alerts().getAll().map { it.toDomain() })
    }

    @Test
    fun `regla editada justo antes del commit atomico no se borra ni notifica`() = runTest {
        val original = rule(id = "a", minutesAhead = 5, createdAtMs = now - 5_000L)
        val edited = original.copy(minutesAhead = 2, createdAtMs = now)
        db.alerts().insert(original.toEntity())

        val feeds = mutableMapOf("340" to liveFeed(now, arrival(lineId = "5", minutes = 4, fetchedAtMs = now)))
        val notified = mutableListOf<Firing>()
        val runner = AlertTickRunner(
            readRules = { db.alerts().getAll().map { it.toDomain() } },
            consumeIfUnchanged = { expected, canNotifyNow, publish ->
                // Simula edición concurrente justo antes de entrar en la transacción de consumo.
                db.alerts().update(edited.toEntity())
                consumeIfUnchanged(expected, canNotifyNow, publish)
            },
            readFeeds = { feeds.toMap() },
            fetchStops = { },
            alertsConfig = { AlertsConfig() },
            pollingConfig = { PollingConfig() },
            freshnessConfig = { FreshnessConfig() },
            nowMs = { now },
            canNotifyAlert = { true },
            canNotifyWatchExpired = { true },
            onNotifyArrival = { f, _, _ -> notified += f },
            onNotifyWatchExpired = { _, _ -> },
            onUpdateMonitoring = { _, _ -> },
            unnotified = UnnotifiedAlertRegistry(),
        )

        val tick = runner.executeTick(baseMs = 30_000L, troubleSinceMs = null)
        assertTrue("No debe notificar si la regla ya cambió antes del borrado", notified.isEmpty())
        assertEquals(edited, db.alerts().findById("a")?.toDomain())
        assertEquals(EngineAction.STOP_IDLE, tick.action)
        // Al parar, resumeAfterStop relee la BD y detecta la nueva regla editada.
        assertTrue(
            resumeAfterStop(
                action = tick.action,
                rules = db.alerts().getAll().map { it.toDomain() },
                nowMs = now,
                canNotify = { true },
            ),
        )
    }

    @Test
    fun `fallo al publicar notificacion SecurityException no borra regla ni entra en bucle`() = runTest {
        val original = rule(id = "a", minutesAhead = 5, createdAtMs = now - 10_000L)
        db.alerts().insert(original.toEntity())

        val feeds = mutableMapOf("340" to liveFeed(now, arrival(lineId = "5", minutes = 3, fetchedAtMs = now)))
        val registry = UnnotifiedAlertRegistry()
        var failPublish = true
        val notified = mutableListOf<Firing>()

        val runner = AlertTickRunner(
            readRules = { db.alerts().getAll().map { it.toDomain() } },
            consumeIfUnchanged = ::consumeIfUnchanged,
            readFeeds = { feeds.toMap() },
            fetchStops = { },
            alertsConfig = { AlertsConfig() },
            pollingConfig = { PollingConfig() },
            freshnessConfig = { FreshnessConfig() },
            nowMs = { now },
            canNotifyAlert = { true },
            canNotifyWatchExpired = { true },
            onNotifyArrival = { f, _, _ ->
                if (failPublish) throw SecurityException("POST_NOTIFICATIONS revoked mid-flight")
                notified += f
            },
            onNotifyWatchExpired = { _, _ -> },
            onUpdateMonitoring = { _, _ -> },
            unnotified = registry,
        )

        // Si falla la publicación dentro de la transacción, NO se confirma dao.delete y se retiene sin bucle.
        val tick1 = runner.executeTick(baseMs = 30_000L, troubleSinceMs = null)
        assertTrue(notified.isEmpty())
        assertEquals("La regla debe conservarse en BD si falla notify", original, db.alerts().findById("a")?.toDomain())
        assertEquals(EngineAction.STOP_IDLE, tick1.action)

        val currentRules = db.alerts().getAll().map { it.toDomain() }
        val suppressed = registry.prune(currentRules, canNotifyAlert = { true }, canNotifyWatchExpired = { true })
        assertFalse(
            resumeAfterStop(
                action = tick1.action,
                rules = currentRules,
                nowMs = now,
                canNotify = { true },
                skipRuleIds = suppressed.keys,
            ),
        )
        var starts = 0
        repeat(3) {
            ensureMonitoring(
                rules = currentRules,
                nowMs = now,
                isRunning = { false },
                canNotifyAlert = { true },
                canNotifyWatchExpired = { true },
                unnotified = registry,
                startService = {
                    starts++
                    true
                },
            )
        }
        assertEquals("No debe reintentar en bucle tras PUBLISH_FAILED", 0, starts)

        // Si el usuario edita/rearma la regla y la publicación vuelve a funcionar, se libera y consume limpio.
        failPublish = false
        val rearmed = original.copy(createdAtMs = now)
        db.alerts().update(rearmed.toEntity())
        ensureMonitoring(
            rules = listOf(rearmed),
            nowMs = now,
            isRunning = { false },
            canNotifyAlert = { true },
            canNotifyWatchExpired = { true },
            unnotified = registry,
            startService = {
                starts++
                true
            },
        )
        assertEquals(1, starts)

        val tick2 = runner.executeTick(baseMs = 30_000L, troubleSinceMs = null)
        assertEquals(listOf("a"), notified.map { it.rule.id })
        assertNull(db.alerts().findById("a"))
        assertEquals(EngineAction.STOP_IDLE, tick2.action)
    }

    @Test
    fun `canal bloqueado justo antes del commit no borra regla ni notifica ni entra en bucle`() = runTest {
        val original = rule(id = "a", minutesAhead = 5)
        db.alerts().insert(original.toEntity())

        var channelAllowed = true
        val feeds = mutableMapOf("340" to liveFeed(now, arrival(lineId = "5", minutes = 3, fetchedAtMs = now)))
        val registry = UnnotifiedAlertRegistry()
        val notified = mutableListOf<Firing>()

        val runner = AlertTickRunner(
            readRules = { db.alerts().getAll().map { it.toDomain() } },
            consumeIfUnchanged = { expected, canNotifyNow, publish ->
                // El usuario bloquea el canal en la ventana justo antes de confirmar el consumo.
                channelAllowed = false
                consumeIfUnchanged(expected, canNotifyNow, publish)
            },
            readFeeds = { feeds.toMap() },
            fetchStops = { },
            alertsConfig = { AlertsConfig() },
            pollingConfig = { PollingConfig() },
            freshnessConfig = { FreshnessConfig() },
            nowMs = { now },
            canNotifyAlert = { channelAllowed },
            canNotifyWatchExpired = { channelAllowed },
            onNotifyArrival = { f, _, _ -> notified += f },
            onNotifyWatchExpired = { _, _ -> },
            onUpdateMonitoring = { _, _ -> },
            unnotified = registry,
        )

        val tick = runner.executeTick(baseMs = 30_000L, troubleSinceMs = null)
        assertTrue(notified.isEmpty())
        assertEquals(original, db.alerts().findById("a")?.toDomain())
        assertEquals(EngineAction.STOP_IDLE, tick.action)

        var starts = 0
        ensureMonitoring(
            rules = listOf(original),
            nowMs = now,
            isRunning = { false },
            canNotifyAlert = { channelAllowed },
            canNotifyWatchExpired = { channelAllowed },
            unnotified = registry,
            startService = {
                starts++
                true
            },
        )
        assertEquals(0, starts)
    }

    @Test
    fun `disparo unico y dedup consume una sola vez y no notifica dos veces`() = runTest {
        val original = rule(id = "a", minutesAhead = 5)
        db.alerts().insert(original.toEntity())

        val feeds = mutableMapOf("340" to liveFeed(now, arrival(lineId = "5", minutes = 3, fetchedAtMs = now)))
        val notified = mutableListOf<Firing>()
        val runner = AlertTickRunner(
            readRules = { db.alerts().getAll().map { it.toDomain() } },
            consumeIfUnchanged = ::consumeIfUnchanged,
            readFeeds = { feeds.toMap() },
            fetchStops = { },
            alertsConfig = { AlertsConfig() },
            pollingConfig = { PollingConfig() },
            freshnessConfig = { FreshnessConfig() },
            nowMs = { now },
            canNotifyAlert = { true },
            canNotifyWatchExpired = { true },
            onNotifyArrival = { f, _, _ -> notified += f },
            onNotifyWatchExpired = { _, _ -> },
            onUpdateMonitoring = { _, _ -> },
            unnotified = UnnotifiedAlertRegistry(),
        )

        val tick1 = runner.executeTick(baseMs = 30_000L, troubleSinceMs = null)
        assertEquals(1, notified.size)
        assertEquals("a", notified.single().rule.id)
        assertNull(db.alerts().findById("a"))
        assertEquals(EngineAction.STOP_IDLE, tick1.action)

        val tick2 = runner.executeTick(baseMs = 30_000L, troubleSinceMs = null)
        assertEquals(1, notified.size)
        assertEquals(EngineAction.STOP_IDLE, tick2.action)
    }

    @Test
    fun `watchExpired rearmada durante fetch no se borra ni notifica expiracion`() = runTest {
        val alertsCfg = AlertsConfig(maxWatchHours = 3)
        val oldRule = rule(id = "a", createdAtMs = now - 3 * 3_600_000L)
        val rearmed = oldRule.copy(createdAtMs = now)
        db.alerts().insert(oldRule.toEntity())

        val feeds = mutableMapOf<String, StopFeeds>()
        val expiredNotified = mutableListOf<AlertRule>()
        val runner = AlertTickRunner(
            readRules = { db.alerts().getAll().map { it.toDomain() } },
            consumeIfUnchanged = ::consumeIfUnchanged,
            readFeeds = { feeds.toMap() },
            fetchStops = { stops ->
                db.alerts().update(rearmed.toEntity())
                stops.forEach { stopId -> feeds[stopId] = liveFeed(now, arrival(lineId = "28", minutes = 10, fetchedAtMs = now)) }
            },
            alertsConfig = { alertsCfg },
            pollingConfig = { PollingConfig() },
            freshnessConfig = { FreshnessConfig() },
            nowMs = { now },
            canNotifyAlert = { true },
            canNotifyWatchExpired = { true },
            onNotifyArrival = { _, _, _ -> },
            onNotifyWatchExpired = { r, _ -> expiredNotified += r },
            onUpdateMonitoring = { _, _ -> },
            unnotified = UnnotifiedAlertRegistry(),
        )

        val tick = runner.executeTick(baseMs = 30_000L, troubleSinceMs = null)
        assertTrue(expiredNotified.isEmpty())
        assertEquals(rearmed, db.alerts().findById("a")?.toDomain())
        assertEquals(EngineAction.CONTINUE, tick.action)
        assertTrue(tick.immediateNextTick)
    }

    // --- Regresión P1: caducidad real de frescura + watchExpired exige respuesta válida de ESA vuelta ---

    @Test
    fun `watchExpired no se borra con apiError reciente que reutiliza lastValid Empty ni con fetch fallido`() = runTest {
        val pollingCfg = PollingConfig(baseBackgroundSec = 30, fetchSlackSec = 5)
        val alertsCfg = AlertsConfig(maxWatchHours = 3)
        val oldRule = rule(id = "a", createdAtMs = now - 3 * 3_600_000L)
        db.alerts().insert(oldRule.toEntity())

        // Último feed es API_ERROR hace 2 s (< fetchSlackSec=5 s), pero lastValid sigue siendo EMPTY hace 30 s.
        // feedView devolvería ArrivalsView.Empty a partir de lastValid: NO debe borrar el aviso sin respuesta fresca.
        val lastValidEmpty = StopFeed(StopFeedStatus.EMPTY, emptyList(), null, now - 30_000L)
        val recentError = StopFeed(StopFeedStatus.API_ERROR, emptyList(), null, now - 2_000L)
        val feeds = mutableMapOf("340" to StopFeeds(latest = recentError, lastValid = lastValidEmpty, history = listOf(lastValidEmpty, recentError)))
        val expiredNotified = mutableListOf<AlertRule>()
        var fetchCalls = 0
        var nextFetchReturnsValidEmpty = false

        val runner = AlertTickRunner(
            readRules = { db.alerts().getAll().map { it.toDomain() } },
            consumeIfUnchanged = ::consumeIfUnchanged,
            readFeeds = { feeds.toMap() },
            fetchStops = { stops ->
                fetchCalls++
                stops.forEach { stopId ->
                    val feed = if (nextFetchReturnsValidEmpty) {
                        StopFeed(StopFeedStatus.EMPTY, emptyList(), null, now)
                    } else {
                        StopFeed(StopFeedStatus.API_ERROR, emptyList(), null, now)
                    }
                    val prev = feeds[stopId]
                    val valid = if (feed.status == StopFeedStatus.API_ERROR) prev?.lastValid else feed
                    feeds[stopId] = StopFeeds(latest = feed, lastValid = valid, history = prev?.history.orEmpty() + feed)
                }
            },
            alertsConfig = { alertsCfg },
            pollingConfig = { pollingCfg },
            freshnessConfig = { FreshnessConfig() },
            nowMs = { now },
            canNotifyAlert = { true },
            canNotifyWatchExpired = { true },
            onNotifyArrival = { _, _, _ -> },
            onNotifyWatchExpired = { r, _ -> expiredNotified += r },
            onUpdateMonitoring = { _, _ -> },
            unnotified = UnnotifiedAlertRegistry(),
        )

        // Vuelta 1: API_ERROR hace 2 s -> margen anti-martilleo evita fetch, pero NO se borra usando lastValid.
        val tick1 = runner.executeTick(baseMs = 30_000L, troubleSinceMs = null)
        assertEquals(0, fetchCalls)
        assertTrue(expiredNotified.isEmpty())
        assertNotNull("No debe borrar el aviso usando lastValid cuando no hubo respuesta válida en esta vuelta", db.alerts().findById("a"))
        assertEquals(EngineAction.CONTINUE, tick1.action)

        // Vuelta 2 (+5 s): sí reintenta fetch, pero el upstream vuelve a devolver API_ERROR (conservando lastValid=EMPTY).
        // Tampoco debe borrarse el aviso porque la respuesta de esta vuelta fue API_ERROR.
        now += 5_000L
        val tick2 = runner.executeTick(baseMs = 30_000L, troubleSinceMs = tick1.troubleSinceMs)
        assertEquals(1, fetchCalls)
        assertTrue(expiredNotified.isEmpty())
        assertNotNull("Un fetch fallido con lastValid antiguo no puede marcar watchExpired", db.alerts().findById("a"))
        assertEquals(EngineAction.CONTINUE, tick2.action)

        // Vuelta 3 (+5 s): respuesta real EMPTY obtenida en esta vuelta -> ahora sí expira, notifica y borra.
        now += 5_000L
        nextFetchReturnsValidEmpty = true
        val tick3 = runner.executeTick(baseMs = 30_000L, troubleSinceMs = tick2.troubleSinceMs)
        assertEquals(2, fetchCalls)
        assertEquals(listOf("a"), expiredNotified.map { it.id })
        assertNull(db.alerts().findById("a"))
        assertEquals(EngineAction.STOP_IDLE, tick3.action)
    }

    @Test
    fun `watchExpired con feed cacheado sin llegadas fuerza consulta fresca antes de decidir`() = runTest {
        val alertsCfg = AlertsConfig(maxWatchHours = 3)
        val oldRule = rule(id = "a", createdAtMs = now - 3 * 3_600_000L)
        db.alerts().insert(oldRule.toEntity())

        // Feed cacheado hace 10 s (< 25 s del intervalo normal) sin bus de línea 5.
        val cachedFeed = StopFeed(StopFeedStatus.OK, listOf(arrival(lineId = "28", minutes = 10, fetchedAtMs = now - 10_000L)), null, now - 10_000L)
        val feeds = mutableMapOf("340" to StopFeeds(latest = cachedFeed, lastValid = cachedFeed, history = listOf(cachedFeed)))
        val expiredNotified = mutableListOf<AlertRule>()
        var fetchCalls = 0

        val runner = AlertTickRunner(
            readRules = { db.alerts().getAll().map { it.toDomain() } },
            consumeIfUnchanged = ::consumeIfUnchanged,
            readFeeds = { feeds.toMap() },
            fetchStops = { stops ->
                fetchCalls++
                // La consulta fresca confirma que SÍ acaba de aparecer un bus de la línea 5.
                stops.forEach { stopId -> feeds[stopId] = liveFeed(now, arrival(lineId = "5", minutes = 15, fetchedAtMs = now)) }
            },
            alertsConfig = { alertsCfg },
            pollingConfig = { PollingConfig(baseBackgroundSec = 30, fetchSlackSec = 5) },
            freshnessConfig = { FreshnessConfig() },
            nowMs = { now },
            canNotifyAlert = { true },
            canNotifyWatchExpired = { true },
            onNotifyArrival = { _, _, _ -> },
            onNotifyWatchExpired = { r, _ -> expiredNotified += r },
            onUpdateMonitoring = { _, _ -> },
            unnotified = UnnotifiedAlertRegistry(),
        )

        val tick1 = runner.executeTick(baseMs = 30_000L, troubleSinceMs = null)
        assertEquals("Candidato a watchExpired debe forzar fetch aunque haya feed cacheado", 1, fetchCalls)
        assertTrue(expiredNotified.isEmpty())
        assertNotNull("El bus fresco salva el aviso", db.alerts().findById("a"))
        assertEquals(EngineAction.CONTINUE, tick1.action)

        // Tras recuperarse el bus de línea 5, 5 s después no vuelve a forzar fetch (sin martilleo).
        now += 5_000L
        val tick2 = runner.executeTick(baseMs = 30_000L, troubleSinceMs = tick1.troubleSinceMs)
        assertEquals(1, fetchCalls)
        assertEquals(EngineAction.CONTINUE, tick2.action)
    }

    @Test
    fun `feed caducado con sondeo 120s fuerza consulta, no borra aviso agotado y no martillea al recuperar`() = runTest {
        val pollingCfg = PollingConfig(baseBackgroundSec = 120, fetchSlackSec = 5)
        val freshnessCfg = FreshnessConfig(freshMaxSec = 45, staleMaxSec = 90)
        val alertsCfg = AlertsConfig(maxWatchHours = 3)
        val oldRule = rule(id = "a", createdAtMs = now - 3 * 3_600_000L)
        db.alerts().insert(oldRule.toEntity())

        // Feed previo con 100 s de edad (> staleMaxSec=90, pero < 120s-5s=115s).
        val expiredFeed = StopFeed(StopFeedStatus.OK, listOf(arrival(lineId = "5", minutes = 20, fetchedAtMs = now - 100_000L)), null, now - 100_000L)
        val feeds = mutableMapOf("340" to StopFeeds(latest = expiredFeed, lastValid = expiredFeed, history = listOf(expiredFeed)))
        val expiredNotified = mutableListOf<AlertRule>()
        var fetchCalls = 0

        val runner = AlertTickRunner(
            readRules = { db.alerts().getAll().map { it.toDomain() } },
            consumeIfUnchanged = ::consumeIfUnchanged,
            readFeeds = { feeds.toMap() },
            fetchStops = { stops ->
                fetchCalls++
                stops.forEach { stopId -> feeds[stopId] = liveFeed(now, arrival(lineId = "5", minutes = 20, fetchedAtMs = now)) }
            },
            alertsConfig = { alertsCfg },
            pollingConfig = { pollingCfg },
            freshnessConfig = { freshnessCfg },
            nowMs = { now },
            canNotifyAlert = { true },
            canNotifyWatchExpired = { true },
            onNotifyArrival = { _, _, _ -> },
            onNotifyWatchExpired = { r, _ -> expiredNotified += r },
            onUpdateMonitoring = { _, _ -> },
            unnotified = UnnotifiedAlertRegistry(),
        )

        val tick1 = runner.executeTick(baseMs = 120_000L, troubleSinceMs = null)
        assertEquals("Debe consultar porque el feed superó staleMaxSec", 1, fetchCalls)
        assertTrue(expiredNotified.isEmpty())
        assertNotNull("El aviso sigue vivo al recuperarse un bus de la línea", db.alerts().findById("a"))
        assertEquals(EngineAction.CONTINUE, tick1.action)

        // 10 s después de recuperarse, el feed es FRESH y < 115 s: no debe martillear la red.
        now += 10_000L
        val tick2 = runner.executeTick(baseMs = 120_000L, troubleSinceMs = tick1.troubleSinceMs)
        assertEquals("Tras recuperar un feed fresco no debe repetir fetch", 1, fetchCalls)
        assertEquals(EngineAction.CONTINUE, tick2.action)
    }

    @Test
    fun `apiError reciente respeta margen anti-martilleo, no borra aviso agotado y permite recuperacion`() = runTest {
        val pollingCfg = PollingConfig(baseBackgroundSec = 30, fetchSlackSec = 5)
        val alertsCfg = AlertsConfig(maxWatchHours = 3)
        val oldRule = rule(id = "a", createdAtMs = now - 3 * 3_600_000L)
        db.alerts().insert(oldRule.toEntity())

        val recentError = StopFeed(StopFeedStatus.API_ERROR, emptyList(), null, now - 2_000L)
        val feeds = mutableMapOf("340" to StopFeeds(latest = recentError, lastValid = null, history = listOf(recentError)))
        val expiredNotified = mutableListOf<AlertRule>()
        var fetchCalls = 0

        val runner = AlertTickRunner(
            readRules = { db.alerts().getAll().map { it.toDomain() } },
            consumeIfUnchanged = ::consumeIfUnchanged,
            readFeeds = { feeds.toMap() },
            fetchStops = { stops ->
                fetchCalls++
                stops.forEach { stopId -> feeds[stopId] = liveFeed(now, arrival(lineId = "5", minutes = 18, fetchedAtMs = now)) }
            },
            alertsConfig = { alertsCfg },
            pollingConfig = { pollingCfg },
            freshnessConfig = { FreshnessConfig() },
            nowMs = { now },
            canNotifyAlert = { true },
            canNotifyWatchExpired = { true },
            onNotifyArrival = { _, _, _ -> },
            onNotifyWatchExpired = { r, _ -> expiredNotified += r },
            onUpdateMonitoring = { _, _ -> },
            unnotified = UnnotifiedAlertRegistry(),
        )

        // A los 2 s (< fetchSlackSec=5 s) no martillea, pero tampoco borra el aviso por ArrivalsView.Error.
        val tick1 = runner.executeTick(baseMs = 30_000L, troubleSinceMs = null)
        assertEquals(0, fetchCalls)
        assertTrue(expiredNotified.isEmpty())
        assertNotNull("No debe eliminar un aviso agotado sobre una vista Error sin intento", db.alerts().findById("a"))
        assertEquals(EngineAction.CONTINUE, tick1.action)

        // A los +5 s (edad del error = 7 s >= 5 s) sí reintenta y recupera antes de los 25 s del intervalo normal.
        now += 5_000L
        val tick2 = runner.executeTick(baseMs = 30_000L, troubleSinceMs = tick1.troubleSinceMs)
        assertEquals(1, fetchCalls)
        assertNotNull(db.alerts().findById("a"))
        assertNull("Recuperación limpia reinicia troubleSinceMs", tick2.troubleSinceMs)
    }

    // --- Canal no disponible: sin reactivación en bucle ---

    @Test
    fun `aviso agotado sin canal disponible no se reactiva en bucle y se libera al rehabilitar o editar`() = runTest {
        val alertsCfg = AlertsConfig(maxWatchHours = 3)
        val alarmRule = rule(id = "alarm-1", createdAtMs = now - 3 * 3_600_000L, mode = AlertMode.ALARM)
        db.alerts().insert(alarmRule.toEntity())

        var arrivalsChannelEnabled = false
        var serviceStarts = 0
        val registry = UnnotifiedAlertRegistry()
        val feeds = mutableMapOf<String, StopFeeds>()
        val expiredNotified = mutableListOf<AlertRule>()

        val runner = AlertTickRunner(
            readRules = { db.alerts().getAll().map { it.toDomain() } },
            consumeIfUnchanged = ::consumeIfUnchanged,
            readFeeds = { feeds.toMap() },
            fetchStops = { stops ->
                stops.forEach { stopId -> feeds[stopId] = liveFeed(now, arrival(lineId = "28", minutes = 12, fetchedAtMs = now)) }
            },
            alertsConfig = { alertsCfg },
            pollingConfig = { PollingConfig() },
            freshnessConfig = { FreshnessConfig() },
            nowMs = { now },
            canNotifyAlert = { it == AlertMode.ALARM || arrivalsChannelEnabled },
            canNotifyWatchExpired = { arrivalsChannelEnabled },
            onNotifyArrival = { _, _, _ -> },
            onNotifyWatchExpired = { r, _ -> expiredNotified += r },
            onUpdateMonitoring = { _, _ -> },
            unnotified = registry,
        )

        // Tick 1: respuesta real sin bus de línea 5 -> watchExpired con CHANNEL_ARRIVALS bloqueado:
        // no borra, no notifica, registra supresión y para.
        val tick1 = runner.executeTick(baseMs = 30_000L, troubleSinceMs = null)
        assertTrue(expiredNotified.isEmpty())
        assertNotNull(db.alerts().findById("alarm-1"))
        assertEquals(EngineAction.STOP_IDLE, tick1.action)

        val currentRules = db.alerts().getAll().map { it.toDomain() }
        val suppressed = registry.prune(
            currentRules = currentRules,
            canNotifyAlert = { it == AlertMode.ALARM || arrivalsChannelEnabled },
            canNotifyWatchExpired = { arrivalsChannelEnabled },
        )
        assertFalse(
            "resumeAfterStop no debe reanudar el aviso agotado sin canal",
            resumeAfterStop(
                action = tick1.action,
                rules = currentRules,
                nowMs = now,
                canNotify = { it.mode == AlertMode.ALARM || arrivalsChannelEnabled },
                skipRuleIds = suppressed.keys,
                alertsConfig = alertsCfg,
            ),
        )

        // Sucesivos onAppOpened / emisiones de Room no deben reactivar el servicio en bucle.
        repeat(3) {
            ensureMonitoring(
                rules = currentRules,
                nowMs = now,
                alertsConfig = alertsCfg,
                isRunning = { false },
                canNotifyAlert = { it == AlertMode.ALARM || arrivalsChannelEnabled },
                canNotifyWatchExpired = { arrivalsChannelEnabled },
                unnotified = registry,
                startService = {
                    serviceStarts++
                    true
                },
            )
        }
        assertEquals("No debe reactivar en bucle el servicio con el canal bloqueado", 0, serviceStarts)

        // Si el usuario rehabilita CHANNEL_ARRIVALS, ensureMonitoring vuelve a arrancar y el tick notifica y borra.
        arrivalsChannelEnabled = true
        ensureMonitoring(
            rules = currentRules,
            nowMs = now,
            alertsConfig = alertsCfg,
            isRunning = { false },
            canNotifyAlert = { it == AlertMode.ALARM || arrivalsChannelEnabled },
            canNotifyWatchExpired = { arrivalsChannelEnabled },
            unnotified = registry,
            startService = {
                serviceStarts++
                true
            },
        )
        assertEquals(1, serviceStarts)

        val tick2 = runner.executeTick(baseMs = 30_000L, troubleSinceMs = null)
        assertEquals(listOf("alarm-1"), expiredNotified.map { it.id })
        assertNull(db.alerts().findById("alarm-1"))
        assertEquals(EngineAction.STOP_IDLE, tick2.action)
    }

    @Test
    fun `ensureMonitoring no arranca servicio si ningun aviso tiene canal disponible`() {
        val notifRule = rule(id = "n1", mode = AlertMode.NOTIFICATION)
        val alarmRule = rule(id = "a1", mode = AlertMode.ALARM)
        val registry = UnnotifiedAlertRegistry()
        var starts = 0

        ensureMonitoring(
            rules = listOf(notifRule, alarmRule),
            nowMs = now,
            isRunning = { false },
            canNotifyAlert = { false },
            canNotifyWatchExpired = { false },
            unnotified = registry,
            startService = {
                starts++
                true
            },
        )
        assertEquals(0, starts)

        ensureMonitoring(
            rules = listOf(notifRule),
            nowMs = now,
            isRunning = { false },
            canNotifyAlert = { it == AlertMode.ALARM },
            canNotifyWatchExpired = { false },
            unnotified = registry,
            startService = {
                starts++
                true
            },
        )
        assertEquals(0, starts)

        ensureMonitoring(
            rules = listOf(alarmRule),
            nowMs = now,
            isRunning = { false },
            canNotifyAlert = { it == AlertMode.ALARM },
            canNotifyWatchExpired = { false },
            unnotified = registry,
            startService = {
                starts++
                true
            },
        )
        assertEquals(1, starts)
    }

    // --- Resiliencia FGS dataSync (cuota / restricciones Android 12–16) ---

    @Test
    fun `AlertMonitorService start no tumba la app ante cuota dataSync o SecurityException`() {
        val quotaContext = object : ContextWrapper(context) {
            override fun startForegroundService(service: Intent?): ComponentName? {
                throw ForegroundServiceStartNotAllowedException("dataSync quota exhausted")
            }
        }
        assertFalse(AlertMonitorService.start(quotaContext))

        val securityContext = object : ContextWrapper(context) {
            override fun startForegroundService(service: Intent?): ComponentName? {
                throw SecurityException("FGS dataSync denied")
            }
        }
        assertFalse(AlertMonitorService.start(securityContext))
    }

    @Test
    fun `onStartCommand no tumba la app si startForeground falla por cuota dataSync y para limpio`() {
        val controller = Robolectric.buildService(AlertMonitorService::class.java).create()
        val service = controller.get()
        service.foregroundStarter = {
            throw ForegroundServiceStartNotAllowedException("dataSync 6h limit reached")
        }

        val mode = service.onStartCommand(Intent(context, AlertMonitorService::class.java), 0, 1)
        assertEquals(Service.START_NOT_STICKY, mode)
        assertEquals(
            "La vigilancia debe quedar interrumpida si falla startForeground",
            MonitoringStatus.Interrupted(MonitoringStopReason.SERVICE_LOST),
            (service.application as BusDonostiaApp).container.monitoringStore.status.value,
        )
        assertTrue("El servicio debe detenerse limpio al fallar startForeground", shadowOf(service).isStoppedBySelf)
        controller.destroy()
    }

    @Test
    fun `onTimeout detiene el servicio limpio y publica aviso de limite`() {
        createNotificationChannels(context)
        val controller = Robolectric.buildService(AlertMonitorService::class.java).create()
        val service = controller.get()

        service.onTimeout(1, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)

        assertEquals(
            MonitoringStatus.Interrupted(MonitoringStopReason.TIME_LIMIT),
            (service.application as BusDonostiaApp).container.monitoringStore.status.value,
        )
        assertTrue(shadowOf(service).isStoppedBySelf)
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        assertNotNull("Debe notificar el límite de tiempo de Android", shadowOf(nm).getNotification(2))
        controller.destroy()
    }
}
