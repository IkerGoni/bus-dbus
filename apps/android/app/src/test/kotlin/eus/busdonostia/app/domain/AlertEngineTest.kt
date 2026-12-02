package eus.busdonostia.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime

/** Motor de avisos de un solo uso: disparar / seguir / parar y sondeo (04-android-platform.md §1). */
class AlertEngineTest {
    private fun madrid(iso: String): Long = ZonedDateTime.of(LocalDateTime.parse(iso), ZoneId.of("Europe/Madrid")).toInstant().toEpochMilli()

    private val now = madrid("2026-11-23T08:00") // lunes

    private val noServiceStopMs = PollingConfig().noServiceStopMin * 60_000L

    private fun arrival(line: String, minutes: Int, destination: String = "Amara", source: ArrivalSource = ArrivalSource.LIVE) =
        Arrival(line, line, destination, minutes, null, source, now, null)

    private fun live(vararg arrivals: Arrival) = ArrivalsView.Live(arrivals.toList(), null, now)

    private val noService = ArrivalsView.Degraded(DegradedReason.NO_SERVICE, emptyList(), null, now)

    private fun once(id: String, line: String = "5", stop: String = "340", minutesAhead: Int = 5) = AlertRule(
        id = id, stopId = stop, stopName = "Pío Baroja 10", lineId = line, minutesAhead = minutesAhead,
        createdAtMs = now - 1_000,
    )

    @Test
    fun disparaUnaVezYSePara() {
        val tick = evaluateTick(listOf(once("a")), mapOf("340" to live(arrival("5", 4))), now, null)
        val firing = tick.firings.single()
        assertEquals("a", firing.rule.id) // el servicio lo notifica y lo borra
        assertEquals(4, firing.arrival.minutesAtFetch)
        assertEquals(EngineAction.STOP_IDLE, tick.action)
        assertTrue(tick.watching.isEmpty())
    }

    @Test
    fun losQueNoDisparanSiguenVigilados() {
        val tick = evaluateTick(listOf(once("a"), once("b", line = "28")), mapOf("340" to live(arrival("5", 4), arrival("28", 15))), now, null)
        assertEquals(listOf("a"), tick.firings.map { it.rule.id })
        assertEquals(listOf("b"), tick.watching.map { it.id })
        assertEquals(EngineAction.CONTINUE, tick.action)
    }

    @Test
    fun sigueMientrasNoLlegaDentroDeLaAntelacion() {
        val tick = evaluateTick(listOf(once("a")), mapOf("340" to live(arrival("5", 12), arrival("28", 2))), now, null)
        assertTrue(tick.firings.isEmpty())
        assertEquals(EngineAction.CONTINUE, tick.action)
        assertEquals(listOf("a"), tick.watching.map { it.id })
    }

    @Test
    fun avisoRapidoOmiteLaSalidaInminenteYRespetaElDestino() {
        val rule = once("a").copy(destination = "Amara", earliestArrivalAtMs = now + 6 * 60_000L)
        val imminent = arrival("5", 3)
        val next = arrival("5", 9, source = ArrivalSource.SCHEDULED)
        val liveWrongDestination = arrival("5", 9, destination = "Altza")
        val views = mapOf("340" to live(imminent, next, liveWrongDestination))

        val initial = evaluateTick(listOf(rule), views, now, null)
        assertTrue(initial.firings.isEmpty())
        assertEquals(listOf(rule), initial.watching)
        assertEquals(next, alertItem(rule, listOf(imminent, next, liveWrongDestination), now).nextArrival)

        val later = evaluateTick(listOf(rule), views, now + 4 * 60_000L, null)
        assertEquals(next, later.firings.single().arrival)
    }

    @Test
    fun soloVigilaLoQueTocaYAgrupaPorParada() {
        val rules = listOf(
            once("a", stop = "340"),
            once("b", line = "28", stop = "340"),
            once("c", stop = "1").copy(active = false),
        )
        assertEquals(setOf("340"), stopsToPoll(rules, now))
        assertEquals(listOf("a", "b"), rules.filter { isWatching(it, now) }.map { it.id })
        assertFalse(isWatching(once("x").copy(createdAtMs = now - ONCE_TTL_MS - 1), now)) // caducado
    }

    @Test
    fun seParaTras60MinutosSinServicio() {
        val rules = listOf(once("a"), once("b", stop = "1"))
        val start = evaluateTick(rules, mapOf("340" to noService, "1" to ArrivalsView.Error), now, null)
        assertEquals(now, start.troubleSinceMs)
        assertEquals(EngineAction.CONTINUE, start.action)
        val later = now + noServiceStopMs - 1
        assertEquals(EngineAction.CONTINUE, evaluateTick(rules, mapOf("340" to noService, "1" to ArrivalsView.Error), later, now).action)
        val end = evaluateTick(rules, mapOf("340" to noService, "1" to ArrivalsView.Error), now + noServiceStopMs, now)
        assertEquals(EngineAction.STOP_NO_SERVICE, end.action)
        // Basta una parada que responda para reiniciar la cuenta.
        val ok = evaluateTick(rules, mapOf("340" to noService, "1" to live(arrival("13", 20))), now + noServiceStopMs, now)
        assertNull(ok.troubleSinceMs)
        assertEquals(EngineAction.CONTINUE, ok.action)
    }

    @Test
    fun datosViejosSiguenSirviendoYPrefiereEnVivo() {
        val stale = ArrivalsView.Degraded(DegradedReason.STALE, listOf(arrival("5", 6).copy(fetchedAtMs = now - 60_000)), null, now - 60_000)
        val tick = evaluateTick(listOf(once("a")), mapOf("340" to stale), now, null)
        assertEquals(1, tick.firings.size) // 6 min hace 1 min → 5 min
        assertNull(tick.troubleSinceMs)
        val both = live(arrival("5", 3, source = ArrivalSource.SCHEDULED), arrival("5", 4))
        assertEquals(ArrivalSource.LIVE, evaluateTick(listOf(once("a")), mapOf("340" to both), now, null).firings.single().arrival.source)
    }

    @Test
    fun consultaSoloSiTocaPorIntervalo() {
        assertTrue(isFetchDue(null, now, 30_000))
        assertFalse(isFetchDue(now - 10_000, now, 30_000)) // la UI acaba de consultar
        assertTrue(isFetchDue(now - 25_000, now, 30_000))
    }

    @Test
    fun laUiReutilizaLoQueElMotorConsultoHaceMenosDe25s() {
        val engineFeed = StopFeed(StopFeedStatus.OK, listOf(arrival("5", 4)), null, now - 10_000)
        assertEquals(engineFeed, reusableFeed(engineFeed, now, 30_000)) // H16: no se repite la petición
        assertNull(reusableFeed(engineFeed.copy(fetchedAtMs = now - 25_000), now, 30_000))
        assertNull(reusableFeed(null, now, 30_000))
    }

    @Test
    fun sondeoAdaptativoSegunLoQueFaltaParaAvisar() {
        val base = 30_000L
        assertEquals(base, pollDelayMs(0, base))
        assertEquals(base, pollDelayMs(7, base)) // <= 7 min para avisar: cada 30 s
        assertEquals(60_000L, pollDelayMs(8, base))
        assertEquals(60_000L, pollDelayMs(14, base)) // 8..14 min: cada 1 min
        assertEquals(240_000L, pollDelayMs(15, base))
        assertEquals(240_000L, pollDelayMs(30, base)) // 15..30 min: cada 4 min
        assertEquals(600_000L, pollDelayMs(31, base)) // > 30 min: cada 10 min
        assertEquals(60_000L, pollDelayMs(null, base)) // sin bus de la línea, sin servicio o error
        // Aviso 5' con el bus a 40 min (falta 35) → 10 min; a 25 (falta 20) → 4 min; a 15 (falta 10) → 1 min; a 12 (falta 7) → 30 s.
        val rule = once("a")
        assertEquals(600_000L, nextPollDelayMs(listOf(rule), mapOf("340" to live(arrival("5", 40))), now, base))
        assertEquals(240_000L, nextPollDelayMs(listOf(rule), mapOf("340" to live(arrival("5", 25))), now, base))
        assertEquals(60_000L, nextPollDelayMs(listOf(rule), mapOf("340" to live(arrival("5", 15))), now, base))
        assertEquals(base, nextPollDelayMs(listOf(rule), mapOf("340" to live(arrival("5", 12))), now, base))
        // Con varios avisos manda el más urgente.
        val urgent = once("b", line = "28")
        val views = mapOf("340" to live(arrival("5", 25), arrival("28", 7)))
        assertEquals(base, nextPollDelayMs(listOf(rule, urgent), views, now, base))
        // Sin avisos en vigilancia, la base.
        assertEquals(base, nextPollDelayMs(emptyList(), emptyMap(), now, base))
    }

    @Test
    fun sondeoAdaptativoLeeLosEscalonesDePollingConfig() {
        val cfg = PollingConfig(
            baseBackgroundSec = 20,
            noServiceOrErrorMultiplier = 3,
            adaptiveTiers = listOf(AdaptivePollTier(minGapMin = 10, delaySec = 120), AdaptivePollTier(minGapMin = 0, delaySec = 20)),
        )
        assertEquals(20_000L, pollDelayMs(9, cfg))
        assertEquals(120_000L, pollDelayMs(10, cfg))
        assertEquals(60_000L, pollDelayMs(null, cfg)) // base × multiplicador
        assertEquals(20_000L, pollDelayMs(-2, cfg)) // ya dentro de la antelación: la base
        // Valores por defecto (= config.json): los 4 escalones del Sprint 5.0.
        assertEquals(30_000L, pollDelayMs(7))
        assertEquals(60_000L, pollDelayMs(8))
        assertEquals(240_000L, pollDelayMs(15))
        assertEquals(600_000L, pollDelayMs(31))
    }

    @Test
    fun unFalloInesperadoCuentaComoProblemaYAcabaParando() {
        // Primera vuelta fallida: empieza la cuenta y se sigue.
        val first = failedTick(null, now)
        assertEquals(now, first.troubleSinceMs)
        assertEquals(EngineAction.CONTINUE, first.action)
        // Si ya había problemas, la cuenta no se reinicia.
        assertEquals(now - 1_000, failedTick(now - 1_000, now).troubleSinceMs)
        // Fallando seguido (Room roto) llega a noServiceStopMs y se para: no sondea para siempre.
        assertEquals(EngineAction.CONTINUE, failedTick(now, now + noServiceStopMs - 1).action)
        assertEquals(EngineAction.STOP_NO_SERVICE, failedTick(now, now + noServiceStopMs).action)
    }

    @Test
    fun sinPermisoDeNotificacionesNoSeBorraElAviso() {
        val firings = evaluateTick(listOf(once("a")), mapOf("340" to live(arrival("5", 4))), now, null).firings
        assertEquals(listOf("a"), firingsToDelete(firings, canNotify = true).map { it.rule.id })
        // El usuario no lo vería: se queda en Mis avisos (A04 ya avisa de que faltan permisos).
        assertTrue(firingsToDelete(firings, canNotify = false).isEmpty())
    }

    @Test
    fun firingsToDeleteFiltraPorModoYSusCanales() {
        val notifRule = once("notif").copy(mode = AlertMode.NOTIFICATION)
        val alarmRule = once("alarm").copy(mode = AlertMode.ALARM)
        val firings = evaluateTick(listOf(notifRule, alarmRule), mapOf("340" to live(arrival("5", 4))), now, null).firings
        assertEquals(2, firings.size)

        // Si solo se puede notificar la alarma (canal normal bloqueado)
        val deleteAlarmOnly = firingsToDelete(firings) { it.rule.mode == AlertMode.ALARM }
        assertEquals(listOf("alarm"), deleteAlarmOnly.map { it.rule.id })

        // Si solo se puede notificar la normal (canal alarma bloqueado)
        val deleteNotifOnly = firingsToDelete(firings) { it.rule.mode == AlertMode.NOTIFICATION }
        assertEquals(listOf("notif"), deleteNotifOnly.map { it.rule.id })

        // Si ambos canales están permitidos
        val deleteBoth = firingsToDelete(firings) { true }
        assertEquals(listOf("notif", "alarm"), deleteBoth.map { it.rule.id })

        // Si ninguno está permitido
        val deleteNone = firingsToDelete(firings) { false }
        assertTrue(deleteNone.isEmpty())
    }

    @Test
    fun trasPararSeSigueSiSeGuardoUnAvisoEntretanto() {
        val saved = listOf(once("nuevo"))
        // Decidió STOP_IDLE, pero en la BD ya hay otro aviso en vigilancia (H15): se sigue.
        assertTrue(resumeAfterStop(EngineAction.STOP_IDLE, saved, now, canNotify = true))
        // Nada en vigilancia (vacío, pausado o caducado): se para.
        assertFalse(resumeAfterStop(EngineAction.STOP_IDLE, emptyList(), now, canNotify = true))
        assertFalse(resumeAfterStop(EngineAction.STOP_IDLE, listOf(once("p").copy(active = false)), now, canNotify = true))
        // Sin servicio: los avisos siguen en la BD a propósito; no se reanuda.
        assertFalse(resumeAfterStop(EngineAction.STOP_NO_SERVICE, saved, now, canNotify = true))
        // Sin permiso de notificaciones el aviso disparado no se borra: reanudar sería un bucle.
        assertFalse(resumeAfterStop(EngineAction.STOP_IDLE, saved, now, canNotify = false))
    }

    @Test
    fun resumeAfterStopEvitaBucleConCanalesBloqueadosYSkipRuleIds() {
        val alarmRule = once("alarm").copy(mode = AlertMode.ALARM)
        val notifRule = once("notif").copy(mode = AlertMode.NOTIFICATION)
        val newAlarmRule = once("new_alarm").copy(mode = AlertMode.ALARM)
        val expiredRule = once("expired").copy(mode = AlertMode.ALARM)

        // 1. Alarma disparada no borrada (CHANNEL_ALARM bloqueado, CHANNEL_ARRIVALS activo) -> skipRuleIds evita el bucle (false)
        val canNotifyOnlyArrivals: (AlertRule) -> Boolean = { it.mode == AlertMode.NOTIFICATION }
        assertFalse(
            resumeAfterStop(
                action = EngineAction.STOP_IDLE,
                rules = listOf(alarmRule),
                nowMs = now,
                canNotify = canNotifyOnlyArrivals,
                skipRuleIds = setOf("alarm"),
            ),
        )

        // 2. CHANNEL_ARRIVALS bloqueado y CHANNEL_ALARM activo con nueva alarma guardada -> true (sí reanuda)
        val canNotifyOnlyAlarm: (AlertRule) -> Boolean = { it.mode == AlertMode.ALARM }
        assertTrue(
            resumeAfterStop(
                action = EngineAction.STOP_IDLE,
                rules = listOf(notifRule, newAlarmRule),
                nowMs = now,
                canNotify = canNotifyOnlyAlarm,
                skipRuleIds = setOf("notif"),
            ),
        )

        // 3. watchExpired no borrado (CHANNEL_ARRIVALS bloqueado, CHANNEL_ALARM activo) -> skipRuleIds evita el bucle (false)
        assertTrue(
            resumeAfterStop(
                action = EngineAction.STOP_IDLE,
                rules = listOf(expiredRule),
                nowMs = now,
                canNotify = canNotifyOnlyAlarm,
                skipRuleIds = emptySet(),
            ),
        )
        assertFalse(
            resumeAfterStop(
                action = EngineAction.STOP_IDLE,
                rules = listOf(expiredRule),
                nowMs = now,
                canNotify = canNotifyOnlyAlarm,
                skipRuleIds = setOf("expired"),
            ),
        )
    }

    @Test
    fun destinoDelTitulo() {
        assertEquals("Amara", firingDestination(once("a"), arrival("5", 3)))
        assertEquals("Ospitaleak", firingDestination(once("a").copy(destination = "Ospitaleak"), arrival("5", 3, destination = " ")))
        assertNull(firingDestination(once("a").copy(destination = UNKNOWN_DESTINATION), arrival("5", 3, destination = "")))
        assertNull(firingDestination(once("a"), arrival("5", 3, destination = "")))
    }

    @Test
    fun topeDeVigilanciaSinBusQueCoincida() {
        val cfg = AlertsConfig(maxWatchHours = 3)
        val viejo = once("a").copy(createdAtMs = now - 3 * 3_600_000L)
        // Sin bus de la línea en la parada: deja de vigilarse, se notifica y se elimina (A5-09).
        val tick = evaluateTick(listOf(viejo), mapOf("340" to live(arrival("28", 10))), now, null, cfg)
        assertEquals(listOf("a"), tick.watchExpired.map { it.id })
        assertTrue(tick.watching.isEmpty())
        assertEquals(EngineAction.STOP_IDLE, tick.action)
        // Con un bus de la línea (aunque lejos), el aviso es legítimo: se sigue vigilando.
        val conBus = evaluateTick(listOf(viejo), mapOf("340" to live(arrival("5", 90))), now, null, cfg)
        assertTrue(conBus.watchExpired.isEmpty())
        assertEquals(listOf("a"), conBus.watching.map { it.id })
        assertEquals(EngineAction.CONTINUE, conBus.action)
        // Antes del tope, nada expira.
        val joven = once("b").copy(createdAtMs = now - 3 * 3_600_000L + 1)
        assertTrue(evaluateTick(listOf(joven), mapOf("340" to live(arrival("28", 10))), now, null, cfg).watchExpired.isEmpty())
        // El tope sale de la config, no de una constante inline.
        val corto = AlertsConfig(maxWatchHours = 1)
        val unaHora = once("c").copy(createdAtMs = now - 3_600_000L)
        assertEquals(listOf("c"), evaluateTick(listOf(unaHora), mapOf("340" to live(arrival("28", 10))), now, null, corto).watchExpired.map { it.id })
    }

    @Test
    fun watchExpiredNoEliminaAvisoConVistaErrorOLoading() {
        val cfg = AlertsConfig(maxWatchHours = 3)
        val viejo = once("a").copy(createdAtMs = now - 3 * 3_600_000L)

        // Error de red o feed caducado -> ArrivalsView.Error: no debe eliminar el aviso como agotado.
        val tickError = evaluateTick(listOf(viejo), mapOf("340" to ArrivalsView.Error), now, null, cfg)
        assertTrue(tickError.watchExpired.isEmpty())
        assertEquals(listOf("a"), tickError.watching.map { it.id })
        assertEquals(now, tickError.troubleSinceMs)

        // Parada aún sin consultar -> ArrivalsView.Loading: tampoco debe eliminar el aviso.
        val tickLoading = evaluateTick(listOf(viejo), emptyMap(), now, null, cfg)
        assertTrue(tickLoading.watchExpired.isEmpty())
        assertEquals(listOf("a"), tickLoading.watching.map { it.id })

        // Respuesta real sin buses de la línea (Empty) sí agota la vigilancia.
        val tickEmpty = evaluateTick(listOf(viejo), mapOf("340" to ArrivalsView.Empty(null)), now, null, cfg)
        assertEquals(listOf("a"), tickEmpty.watchExpired.map { it.id })
        assertTrue(tickEmpty.watching.isEmpty())
    }

    @Test
    fun isFeedFetchDuePermiteRecuperacionDeApiErrorYEvitaMartilleo() {
        val polling = PollingConfig(baseBackgroundSec = 30, fetchSlackSec = 5)
        val freshness = FreshnessConfig(freshMaxSec = 45, staleMaxSec = 90)
        val intervalMs = 30_000L

        assertTrue(isFeedFetchDue(latest = null, nowMs = now, intervalMs = intervalMs, config = polling, freshnessConfig = freshness))

        val recentError = StopFeed(StopFeedStatus.API_ERROR, emptyList(), null, now - 4_999L)
        assertFalse(isFeedFetchDue(recentError, now, intervalMs, polling, freshness))

        val recoverableError = StopFeed(StopFeedStatus.API_ERROR, emptyList(), null, now - 5_000L)
        assertTrue(isFeedFetchDue(recoverableError, now, intervalMs, polling, freshness))

        val recentOk = StopFeed(StopFeedStatus.OK, listOf(arrival("5", 10)), null, now - 10_000L)
        assertFalse(isFeedFetchDue(recentOk, now, intervalMs, polling, freshness))

        val dueOk = StopFeed(StopFeedStatus.OK, listOf(arrival("5", 10)), null, now - 25_000L)
        assertTrue(isFeedFetchDue(dueOk, now, intervalMs, polling, freshness))
    }

    @Test
    fun isFeedFetchDueFuerzaConsultaSiFeedCaducoPorFrescuraAunqueIntervaloSeaMayor() {
        // Regresión P1: sondeo 120 s, margen 5 s (115 s), staleMaxSec 90 s y feed de edad 100 s.
        val polling = PollingConfig(baseBackgroundSec = 120, fetchSlackSec = 5)
        val freshness = FreshnessConfig(freshMaxSec = 45, staleMaxSec = 90)
        val intervalMs = 120_000L

        val staleValid = StopFeed(StopFeedStatus.OK, listOf(arrival("5", 10)), null, now - 80_000L)
        assertFalse(isFeedFetchDue(staleValid, now, intervalMs, polling, freshness))

        val expiredByFreshness = StopFeed(StopFeedStatus.OK, listOf(arrival("5", 10)), null, now - 100_000L)
        assertTrue(isFeedFetchDue(expiredByFreshness, now, intervalMs, polling, freshness))

        // Tras recuperarse con un dato fresco, vuelve a reutilizarse sin martillear la red.
        val recovered = StopFeed(StopFeedStatus.OK, listOf(arrival("5", 10)), null, now - 10_000L)
        assertFalse(isFeedFetchDue(recovered, now, intervalMs, polling, freshness))
    }

    @Test
    fun reconcileRulesAfterFetchSeparaInmutadasDeEditadasPausadasBorradasYNuevas() {
        val unchanged = once("keep", line = "5")
        val editedBefore = once("edit", line = "28", minutesAhead = 5)
        val editedAfter = editedBefore.copy(minutesAhead = 2, createdAtMs = now)
        val pausedBefore = once("pause", line = "13")
        val pausedAfter = pausedBefore.copy(active = false)
        val deletedBefore = once("del", line = "27")
        val addedAfter = once("new", line = "14")

        val reconciled = reconcileRulesAfterFetch(
            beforeFetch = listOf(unchanged, editedBefore, pausedBefore, deletedBefore),
            afterFetch = listOf(unchanged, editedAfter, pausedAfter, addedAfter),
        )

        assertEquals(listOf("keep"), reconciled.unchanged.map { it.id })
        assertEquals(listOf("edit", "pause", "new"), reconciled.changedOrAdded.map { it.id })
    }

    @Test
    fun pruneUnnotifiedAlertsYMonitorableRulesEvitanBucleSinCanal() {
        val alarm = once("alarm").copy(mode = AlertMode.ALARM)
        val notif = once("notif", line = "28").copy(mode = AlertMode.NOTIFICATION)
        val recorded = mapOf(
            alarm.id to UnnotifiedAlert(alarm, UnnotifiedReason.WATCH_EXPIRED),
            notif.id to UnnotifiedAlert(notif, UnnotifiedReason.FIRING),
        )

        // CHANNEL_ARRIVALS bloqueado, CHANNEL_ALARM activo -> ambos siguen retenidos y ninguno es monitorable.
        val stillBlocked = pruneUnnotifiedAlerts(
            recorded = recorded,
            currentRules = listOf(alarm, notif),
            canNotifyAlert = { it == AlertMode.ALARM },
            canNotifyWatchExpired = { false },
        )
        assertEquals(setOf("alarm", "notif"), stillBlocked.keys)
        assertTrue(
            monitorableRules(
                rules = listOf(alarm, notif),
                nowMs = now,
                canNotifyAlert = { it == AlertMode.ALARM },
                suppressed = stillBlocked,
            ).isEmpty(),
        )

        // Al editar/rearmar la alarma cambia su snapshot -> sale del registro y vuelve a ser monitorable.
        val rearmedAlarm = alarm.copy(createdAtMs = now)
        val afterEdit = pruneUnnotifiedAlerts(
            recorded = stillBlocked,
            currentRules = listOf(rearmedAlarm, notif),
            canNotifyAlert = { it == AlertMode.ALARM },
            canNotifyWatchExpired = { false },
        )
        assertEquals(setOf("notif"), afterEdit.keys)
        assertEquals(
            listOf("alarm"),
            monitorableRules(
                rules = listOf(rearmedAlarm, notif),
                nowMs = now,
                canNotifyAlert = { it == AlertMode.ALARM },
                suppressed = afterEdit,
            ).map { it.id },
        )

        // Al rehabilitar CHANNEL_ARRIVALS se liberan tanto watchExpired como notif.
        val afterChannelRestored = pruneUnnotifiedAlerts(
            recorded = stillBlocked,
            currentRules = listOf(alarm, notif),
            canNotifyAlert = { true },
            canNotifyWatchExpired = { true },
        )
        assertTrue(afterChannelRestored.isEmpty())
    }

    @Test
    fun hasWatchExpiryCandidateYWatchExpiryEligibleStopsExigenRespuestaDeEstaVuelta() {
        val cfg = AlertsConfig(maxWatchHours = 3)
        val viejo = once("a").copy(createdAtMs = now - 3 * 3_600_000L)
        val emptyView = ArrivalsView.Empty(null)
        val withMatchingBus = live(arrival("5", 20))

        assertTrue(hasWatchExpiryCandidate(listOf(viejo), "340", emptyView, now, cfg))
        assertFalse(hasWatchExpiryCandidate(listOf(viejo), "340", withMatchingBus, now, cfg))
        assertFalse(hasWatchExpiryCandidate(listOf(once("joven")), "340", emptyView, now, cfg))

        // Aunque la vista sea Empty/NoService (p. ej. lastValid heredado), si la parada no recibió
        // respuesta válida en esta vuelta (watchExpiryEligibleStops vacío), no puede expirar.
        val blockedExpiry = evaluateTick(
            rules = listOf(viejo),
            views = mapOf("340" to emptyView),
            nowMs = now,
            troubleSinceMs = null,
            alertsConfig = cfg,
            watchExpiryEligibleStops = emptySet(),
        )
        assertTrue(blockedExpiry.watchExpired.isEmpty())
        assertEquals(listOf("a"), blockedExpiry.watching.map { it.id })

        val allowedExpiry = evaluateTick(
            rules = listOf(viejo),
            views = mapOf("340" to emptyView),
            nowMs = now,
            troubleSinceMs = null,
            alertsConfig = cfg,
            watchExpiryEligibleStops = setOf("340"),
        )
        assertEquals(listOf("a"), allowedExpiry.watchExpired.map { it.id })
        assertTrue(allowedExpiry.watching.isEmpty())
    }

    @Test
    fun pruneUnnotifiedAlertsRetienePublishFailedHastaEditarRegla() {
        val rule = once("a")
        val recorded = mapOf(rule.id to UnnotifiedAlert(rule, UnnotifiedReason.PUBLISH_FAILED))

        val stillRetained = pruneUnnotifiedAlerts(
            recorded = recorded,
            currentRules = listOf(rule),
            canNotifyAlert = { true },
            canNotifyWatchExpired = { true },
        )
        assertEquals(setOf("a"), stillRetained.keys)

        val edited = rule.copy(createdAtMs = now)
        val releasedAfterEdit = pruneUnnotifiedAlerts(
            recorded = stillRetained,
            currentRules = listOf(edited),
            canNotifyAlert = { true },
            canNotifyWatchExpired = { true },
        )
        assertTrue(releasedAfterEdit.isEmpty())
    }
}
