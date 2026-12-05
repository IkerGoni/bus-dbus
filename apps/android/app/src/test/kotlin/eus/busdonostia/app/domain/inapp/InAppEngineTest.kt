package eus.busdonostia.app.domain.inapp

import eus.busdonostia.app.domain.AnnouncementConfig
import eus.busdonostia.app.domain.InAppActionDestination
import eus.busdonostia.app.domain.InAppMessagingConfig
import eus.busdonostia.app.domain.LocalizedCopyEntry
import eus.busdonostia.app.domain.LocalizedInAppCopy
import eus.busdonostia.app.domain.ReviewPromptConfig
import eus.busdonostia.app.domain.WhatsNewConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.Method
import java.lang.reflect.Proxy
import java.util.Collections
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking

class InAppEngineTest {
    private val t0 = 1_760_000_000_000L

    private fun copy(label: String) = LocalizedInAppCopy(
        es = LocalizedCopyEntry("Es $label", "Cuerpo $label"),
        eu = LocalizedCopyEntry("Eu $label", "Gorputza $label"),
        en = LocalizedCopyEntry("En $label", "Body $label"),
    )

    private fun announcement(
        id: String,
        revision: Int = 1,
        enabled: Boolean = true,
        minVersion: Int = 1,
        maxVersion: Int? = null,
        startMs: Long = t0 - 1_000L,
        endMs: Long = t0 + 100_000L,
        dest: InAppActionDestination = InAppActionDestination.NONE,
    ) = AnnouncementConfig(
        id = id,
        revision = revision,
        enabled = enabled,
        minVersionCode = minVersion,
        maxVersionCode = maxVersion,
        startEpochMs = startMs,
        endEpochMs = endMs,
        localizedCopy = copy(id),
        actionDestination = dest,
    )

    private fun normalHostUi(route: String = HostUiContext.HOME_ROUTE) = HostUiContext(
        route = route,
        onboardingCompleted = true,
        isWindowFocused = true,
        isActivityResumed = true,
        permissionDialogActive = false,
        alertEditorOpen = false,
        homeSearchActive = false,
        modalSheetOpen = false,
        pendingExternalEntry = false,
    )

    private class FakeInAppMessageStore(
        initial: InAppPersistedState = InAppPersistedState(),
        var failWrites: Boolean = false,
        var failCandidateReservations: Boolean = false,
        var failCommitReview: Boolean = false,
        var failClearPendingReview: Boolean = false,
        var throwOnWrite: Boolean = false,
    ) : InAppMessageStore {
        var state: InAppPersistedState = initial
        var reserveAnnouncementCalls: Int = 0
        var reserveWhatsNewCalls: Int = 0
        var reserveReviewCalls: Int = 0
        var commitReviewCalls: Int = 0
        var clearPendingReviewCalls: Int = 0

        override suspend fun read(): InAppPersistedState? = state

        override suspend fun recordInstallMetadata(
            lastSeenVersionCode: Int,
            lastWhatsNewVersionCode: Int?,
            pendingWhatsNewVersionCode: Int?,
        ): Boolean {
            if (throwOnWrite) error("disk io error")
            if (failWrites) return false
            state = state.copy(
                lastSeenVersionCode = lastSeenVersionCode,
                lastWhatsNewVersionCode = lastWhatsNewVersionCode,
                pendingWhatsNewVersionCode = pendingWhatsNewVersionCode,
            )
            return true
        }

        override suspend fun reserveAnnouncement(marker: ConsumedAnnouncementMarker): Boolean {
            reserveAnnouncementCalls++
            if (throwOnWrite) error("disk io error")
            if (failWrites || failCandidateReservations) return false
            val existing = state.consumedAnnouncements
            val updated = if (existing.any { it.id == marker.id && it.revision == marker.revision }) {
                existing
            } else {
                existing + marker
            }
            state = state.copy(consumedAnnouncements = updated)
            return true
        }

        override suspend fun reserveWhatsNew(versionCode: Int): Boolean {
            reserveWhatsNewCalls++
            if (throwOnWrite) error("disk io error")
            if (failWrites || failCandidateReservations) return false
            state = state.copy(
                lastSeenVersionCode = state.lastSeenVersionCode ?: versionCode,
                lastWhatsNewVersionCode = versionCode,
                pendingWhatsNewVersionCode = null,
            )
            return true
        }

        override suspend fun recordArrivalDay(localDateKey: String): Boolean {
            if (throwOnWrite) error("disk io error")
            if (failWrites) return false
            state = state.copy(activeArrivalDayKeys = state.activeArrivalDayKeys + localDateKey)
            return true
        }

        override suspend fun reserveReviewAttempt(attemptEpochMs: Long): Boolean {
            reserveReviewCalls++
            if (throwOnWrite) error("disk io error")
            if (failWrites || failCandidateReservations) return false
            state = state.copy(pendingReviewAttemptMs = attemptEpochMs)
            return true
        }

        override suspend fun commitReviewAttempt(attemptEpochMs: Long): Boolean {
            commitReviewCalls++
            if (throwOnWrite) error("disk io error")
            if (failWrites || failCommitReview) return false
            state = state.copy(
                lastReviewAttemptMs = attemptEpochMs,
                pendingReviewAttemptMs = null,
            )
            return true
        }

        override suspend fun clearPendingReviewAttempt(): Boolean {
            clearPendingReviewCalls++
            if (throwOnWrite) error("disk io error")
            if (failWrites || failClearPendingReview) return false
            state = state.copy(pendingReviewAttemptMs = null)
            return true
        }
    }

    @Test
    fun disparadoresSimultaneosYConcurrenciaRealRespetanPrioridadYCupoUnoPorSesion() = runTest {
        // Parte A: concurrencia real con barrera dentro de la reserva (3 corrutinas compiten por el mutex)
        val backingStore = FakeInAppMessageStore(
            initial = InAppPersistedState(lastSeenVersionCode = 5, lastWhatsNewVersionCode = 5),
        )
        val reserveEntered = CompletableDeferred<Unit>()
        val releaseReserve = CompletableDeferred<Unit>()
        var reserveCalls = 0
        val gatedStore = object : InAppMessageStore by backingStore {
            override suspend fun reserveAnnouncement(marker: ConsumedAnnouncementMarker): Boolean {
                reserveCalls++
                reserveEntered.complete(Unit)
                releaseReserve.await()
                return backingStore.reserveAnnouncement(marker)
            }
        }
        val annConcurrent = announcement("concurrent-a", dest = InAppActionDestination.ALERTS)
        var reviewsInConcurrent = 0
        val concurrentCoord = InAppMessageCoordinator(
            store = gatedStore,
            installMetadataReader = { InstallMetadataSnapshot(5, 100L, 100L) },
            currentVersionCodeProvider = { 5 },
            configProvider = {
                InAppMessagingConfig(
                    whatsNew = WhatsNewConfig(enabled = false),
                    announcement = annConcurrent,
                    review = ReviewPromptConfig(enabled = true, minDistinctDays = 1),
                )
            },
            nowMs = { t0 },
            isReviewAvailable = { true },
        )
        coroutineScope {
            val j1 = async(start = CoroutineStart.UNDISPATCHED) {
                concurrentCoord.evaluateAutomatic(::normalHostUi) { reviewsInConcurrent++; ReviewLaunchResult.Launched }
            }
            reserveEntered.await()
            val j2 = async(start = CoroutineStart.UNDISPATCHED) {
                concurrentCoord.evaluateAutomatic(::normalHostUi) { reviewsInConcurrent++; ReviewLaunchResult.Launched }
            }
            val j3 = async(start = CoroutineStart.UNDISPATCHED) {
                concurrentCoord.evaluateAutomatic(::normalHostUi) { reviewsInConcurrent++; ReviewLaunchResult.Launched }
            }
            assertEquals(1, reserveCalls)
            releaseReserve.complete(Unit)
            j1.await()
            j2.await()
            j3.await()
        }
        assertEquals(1, reserveCalls)
        assertEquals(0, reviewsInConcurrent)
        assertEquals(InAppPresentation.Announcement(annConcurrent), concurrentCoord.activeShowing.value?.presentation)

        // Parte B: prioridad determinista ANNOUNCEMENT > WHATS_NEW > REVIEW entre sesiones
        val store = FakeInAppMessageStore(
            initial = InAppPersistedState(
                lastSeenVersionCode = 4,
                activeArrivalDayKeys = setOf("2026-12-01", "2026-12-02", "2026-12-03"),
            ),
        )
        val firstAnn = announcement("b-notice")
        val secondAnn = announcement("a-notice", dest = InAppActionDestination.ALERTS)
        val cfg = InAppMessagingConfig(
            whatsNew = WhatsNewConfig(enabled = true),
            announcement = firstAnn,
            announcements = listOf(secondAnn),
            review = ReviewPromptConfig(enabled = true, minDistinctDays = 3, cooldownDays = 120),
        )
        var reviewsLaunched = 0
        val coordinator = InAppMessageCoordinator(
            store = store,
            installMetadataReader = { InstallMetadataSnapshot(versionCode = 5, firstInstallTimeMs = 100L, lastUpdateTimeMs = 200L) },
            currentVersionCodeProvider = { 5 },
            configProvider = { cfg },
            nowMs = { t0 },
            isReviewAvailable = { true },
        )

        coordinator.evaluateAutomatic(::normalHostUi) { reviewsLaunched++; ReviewLaunchResult.Launched }
        assertEquals(InAppPresentation.Announcement(secondAnn), coordinator.activeShowing.value?.presentation)

        coordinator.dismissActive()
        coordinator.evaluateAutomatic(::normalHostUi) { reviewsLaunched++; ReviewLaunchResult.Launched }
        assertNull(coordinator.activeShowing.value)
        assertEquals(0, reviewsLaunched)

        coordinator.onNewForegroundSession()
        coordinator.evaluateAutomatic(::normalHostUi) { reviewsLaunched++; ReviewLaunchResult.Launched }
        assertEquals(InAppPresentation.Announcement(firstAnn), coordinator.activeShowing.value?.presentation)
        coordinator.dismissActive()

        coordinator.onNewForegroundSession()
        coordinator.evaluateAutomatic(::normalHostUi) { reviewsLaunched++; ReviewLaunchResult.Launched }
        assertEquals(InAppPresentation.WhatsNew(versionCode = 5, manual = false), coordinator.activeShowing.value?.presentation)
        coordinator.dismissActive()

        coordinator.onNewForegroundSession()
        coordinator.evaluateAutomatic(::normalHostUi) { reviewsLaunched++; ReviewLaunchResult.Launched }
        assertNull(coordinator.activeShowing.value)
        assertEquals(1, reviewsLaunched)
    }

    @Test
    fun falloDeReservaTrasInicializarMetadatosSuprimeCandidatoSinMostrarNiLanzarReview() = runTest {
        // 1. Inicializar metadatos correctamente primero, y luego fallar específicamente en cada reserva
        val store = FakeInAppMessageStore(
            initial = InAppPersistedState(
                lastSeenVersionCode = 4,
                activeArrivalDayKeys = setOf("2026-12-01", "2026-12-02", "2026-12-03"),
            ),
        )
        var currentCfg = InAppMessagingConfig(
            whatsNew = WhatsNewConfig(enabled = true),
            announcement = announcement("a1"),
            review = ReviewPromptConfig(enabled = true, minDistinctDays = 3, cooldownDays = 120),
        )
        var launchCalls = 0
        val events = mutableListOf<InAppTelemetryEvent>()
        val coordinator = InAppMessageCoordinator(
            store = store,
            installMetadataReader = { InstallMetadataSnapshot(5, 100L, 200L) },
            currentVersionCodeProvider = { 5 },
            configProvider = { currentCfg },
            nowMs = { t0 },
            isReviewAvailable = { true },
            onEvent = events::add,
        )

        assertTrue(coordinator.ensureInitialized())
        store.failCandidateReservations = true

        // A) Fallo al reservar Announcement
        coordinator.evaluateAutomatic(::normalHostUi) { launchCalls++; ReviewLaunchResult.Launched }
        assertEquals(1, store.reserveAnnouncementCalls)
        assertNull(coordinator.activeShowing.value)

        // B) Fallo al reservar WhatsNew (anuncio apagado, metadatos ya inicializados)
        currentCfg = currentCfg.copy(announcement = null)
        coordinator.evaluateAutomatic(::normalHostUi) { launchCalls++; ReviewLaunchResult.Launched }
        assertEquals(1, store.reserveWhatsNewCalls)
        assertNull(coordinator.activeShowing.value)

        // C) Fallo al reservar Review (excepción en write tras inicializar): no llama launchReview ni emite telemetría
        currentCfg = currentCfg.copy(whatsNew = WhatsNewConfig(enabled = false))
        store.throwOnWrite = true
        coordinator.evaluateAutomatic(::normalHostUi) { launchCalls++; ReviewLaunchResult.Launched }
        assertEquals(1, store.reserveReviewCalls)
        assertEquals(0, launchCalls)
        assertTrue(events.isEmpty())

        coordinator.requestManual(ManualInAppRequest.WhatsNew)
        assertEquals(InAppPresentation.WhatsNew(versionCode = 5, manual = true), coordinator.activeShowing.value?.presentation)
    }

    @Test
    fun anuncioConsumidoNoVuelveASalirAunqueOtraReservaSupereCaducidadYSeExtiendaVentana() = runTest {
        val oldAnn = announcement("reextended", revision = 1, startMs = t0 - 10_000L, endMs = t0 + 1_000L)
        val otherAnn = announcement("other", revision = 1, startMs = t0 - 1_000L, endMs = t0 + 100_000L)
        val store = FakeInAppMessageStore(
            initial = InAppPersistedState(lastSeenVersionCode = 5, lastWhatsNewVersionCode = 5),
        )
        var now = t0
        var cfg = InAppMessagingConfig(announcement = oldAnn)
        val coordinator = InAppMessageCoordinator(
            store = store,
            installMetadataReader = { InstallMetadataSnapshot(5, 100L, 100L) },
            currentVersionCodeProvider = { 5 },
            configProvider = { cfg },
            nowMs = { now },
            isReviewAvailable = { false },
        )

        // Consumir revision 1
        coordinator.evaluateAutomatic(::normalHostUi) { ReviewLaunchResult.Unavailable }
        assertEquals(InAppPresentation.Announcement(oldAnn), coordinator.activeShowing.value?.presentation)
        coordinator.dismissActive()

        // Avanzar pasado endMs antiguo y reservar otra campaña (sin podar el historial)
        now = t0 + 5_000L
        cfg = InAppMessagingConfig(announcement = otherAnn)
        coordinator.onNewForegroundSession()
        coordinator.evaluateAutomatic(::normalHostUi) { ReviewLaunchResult.Unavailable }
        coordinator.dismissActive()

        // Extender la ventana de la campaña antigua con el mismo (id, revision=1): sigue inelegible
        cfg = InAppMessagingConfig(announcement = oldAnn.copy(endEpochMs = now + 50_000L))
        coordinator.onNewForegroundSession()
        coordinator.evaluateAutomatic(::normalHostUi) { ReviewLaunchResult.Unavailable }
        assertNull(coordinator.activeShowing.value)

        // Subir a revision=2 sí vuelve a ser elegible
        val rev2 = oldAnn.copy(revision = 2, endEpochMs = now + 50_000L)
        cfg = InAppMessagingConfig(announcement = rev2)
        coordinator.onNewForegroundSession()
        coordinator.evaluateAutomatic(::normalHostUi) { ReviewLaunchResult.Unavailable }
        assertEquals(InAppPresentation.Announcement(rev2), coordinator.activeShowing.value?.presentation)
    }

    @Test
    fun campanaCaducadaOApagadaTrasReservaNoSeMuestraNiConfirmaImpresion() = runTest {
        val store = FakeInAppMessageStore(
            initial = InAppPersistedState(lastSeenVersionCode = 5, lastWhatsNewVersionCode = 5),
        )
        val activeAnn = announcement("c1", startMs = t0 - 1_000L, endMs = t0 + 10_000L)
        var currentCfg = InAppMessagingConfig(announcement = activeAnn)
        var now = t0
        val events = mutableListOf<InAppTelemetryEvent>()

        // Caso A: el config cambia a enabled=false justo durante el paso de reserva antes de mostrar.
        val disablingStore = object : InAppMessageStore by store {
            override suspend fun reserveAnnouncement(marker: ConsumedAnnouncementMarker): Boolean {
                val ok = store.reserveAnnouncement(marker)
                currentCfg = currentCfg.copy(announcement = activeAnn.copy(enabled = false))
                return ok
            }
        }
        val coord = InAppMessageCoordinator(
            store = disablingStore,
            installMetadataReader = { InstallMetadataSnapshot(5, 100L, 100L) },
            currentVersionCodeProvider = { 5 },
            configProvider = { currentCfg },
            nowMs = { now },
            isReviewAvailable = { false },
            onEvent = { events += it },
        )
        coord.evaluateAutomatic(::normalHostUi) { ReviewLaunchResult.Unavailable }
        assertNull(coord.activeShowing.value)
        assertTrue(events.isEmpty())

        // Caso B: el reloj supera endEpochMs antes de confirmImpression -> se limpia y no registra IN_APP_SHOWN.
        val activeAnn2 = announcement("c2", startMs = t0 - 1_000L, endMs = t0 + 10_000L)
        currentCfg = InAppMessagingConfig(announcement = activeAnn2)
        val coord2 = InAppMessageCoordinator(
            store = store,
            installMetadataReader = { InstallMetadataSnapshot(5, 100L, 100L) },
            currentVersionCodeProvider = { 5 },
            configProvider = { currentCfg },
            nowMs = { now },
            isReviewAvailable = { false },
            onEvent = { events += it },
        )
        coord2.evaluateAutomatic(::normalHostUi) { ReviewLaunchResult.Unavailable }
        val shown = coord2.activeShowing.value!!
        now = t0 + 10_000L // expira antes de confirmar impresión
        coord2.confirmImpression(shown)
        assertNull(coord2.activeShowing.value)
        assertFalse(InAppTelemetryEvent.IN_APP_SHOWN in events)
    }

    @Test
    fun origenInstalacionLimpiaActualizacionV13SaltoDowngradeYMetadatosAmbiguos() {
        // Instalación limpia (firstInstall == lastUpdate, sin historial)
        assertEquals(
            InstallOrigin.CLEAN_OR_AMBIGUOUS,
            resolveInstallOrigin(5, lastSeenVersionCode = null, firstInstallTimeMs = 1_000L, lastUpdateTimeMs = 1_000L),
        )
        // Actualización desde v1.3 sin historial previo (lastUpdate > firstInstall)
        assertEquals(
            InstallOrigin.UPGRADE,
            resolveInstallOrigin(5, lastSeenVersionCode = null, firstInstallTimeMs = 1_000L, lastUpdateTimeMs = 2_000L),
        )
        // Salto de versiones (v1.2 code 3 -> v1.4 code 5)
        assertEquals(
            InstallOrigin.UPGRADE,
            resolveInstallOrigin(5, lastSeenVersionCode = 3, firstInstallTimeMs = 1_000L, lastUpdateTimeMs = 2_000L),
        )
        // Downgrade
        assertEquals(
            InstallOrigin.DOWNGRADE,
            resolveInstallOrigin(5, lastSeenVersionCode = 6, firstInstallTimeMs = 1_000L, lastUpdateTimeMs = 2_000L),
        )
        // Metadatos faltantes o ambiguos
        assertEquals(
            InstallOrigin.CLEAN_OR_AMBIGUOUS,
            resolveInstallOrigin(5, lastSeenVersionCode = null, firstInstallTimeMs = null, lastUpdateTimeMs = 2_000L),
        )
        assertEquals(
            InstallOrigin.CLEAN_OR_AMBIGUOUS,
            resolveInstallOrigin(5, lastSeenVersionCode = null, firstInstallTimeMs = 0L, lastUpdateTimeMs = 2_000L),
        )
    }

    @Test
    fun downgradeNoDisparaNovedadesAutomaticas() = runTest {
        val store = FakeInAppMessageStore(
            initial = InAppPersistedState(lastSeenVersionCode = 6, lastWhatsNewVersionCode = 6),
        )
        val coordinator = InAppMessageCoordinator(
            store = store,
            installMetadataReader = { InstallMetadataSnapshot(5, 100L, 200L) },
            currentVersionCodeProvider = { 5 },
            configProvider = { InAppMessagingConfig(whatsNew = WhatsNewConfig(enabled = true)) },
            nowMs = { t0 },
            isReviewAvailable = { false },
        )
        coordinator.evaluateAutomatic(::normalHostUi) { ReviewLaunchResult.Unavailable }
        assertNull(coordinator.activeShowing.value)
        assertEquals(5, store.state.lastSeenVersionCode)
    }

    @Test
    fun reviewNoConsumeCooldownSiGatewayNoDisponibleYSoloSeLanzaConTresDiasYCooldown() = runTest {
        val store = FakeInAppMessageStore(
            initial = InAppPersistedState(
                lastSeenVersionCode = 5,
                lastWhatsNewVersionCode = 5,
                activeArrivalDayKeys = setOf("2026-12-01", "2026-12-02", "2026-12-03"),
            ),
        )
        val cfg = InAppMessagingConfig(
            whatsNew = WhatsNewConfig(enabled = false),
            review = ReviewPromptConfig(enabled = true, minDistinctDays = 3, cooldownDays = 120),
        )
        var gatewayAvailable = false
        var now = t0
        var reviewOutcome: ReviewLaunchResult = ReviewLaunchResult.Launched
        val events = mutableListOf<InAppTelemetryEvent>()

        val coordinator = InAppMessageCoordinator(
            store = store,
            installMetadataReader = { InstallMetadataSnapshot(5, 100L, 100L) },
            currentVersionCodeProvider = { 5 },
            configProvider = { cfg },
            nowMs = { now },
            isReviewAvailable = { gatewayAvailable },
            onEvent = { events += it },
        )

        // Gateway no disponible -> NO reserva cooldown ni registra REVIEW_ATTEMPTED
        coordinator.evaluateAutomatic(::normalHostUi) { reviewOutcome }
        assertEquals(0, store.reserveReviewCalls)
        assertNull(store.state.lastReviewAttemptMs)
        assertFalse(InAppTelemetryEvent.REVIEW_ATTEMPTED in events)

        // Gateway disponible pero launchReview devuelve Unavailable -> limpia pending sin quemar cooldown ni TELEMETRY
        gatewayAvailable = true
        reviewOutcome = ReviewLaunchResult.Unavailable
        coordinator.onNewForegroundSession()
        coordinator.evaluateAutomatic(::normalHostUi) { reviewOutcome }
        assertEquals(1, store.reserveReviewCalls)
        assertEquals(0, store.commitReviewCalls)
        assertEquals(1, store.clearPendingReviewCalls)
        assertNull(store.state.lastReviewAttemptMs)
        assertNull(store.state.pendingReviewAttemptMs)
        assertFalse(InAppTelemetryEvent.REVIEW_ATTEMPTED in events)

        // Si ya había un intento previo expirado y launchReview devuelve QuotaSkipped, conserva el previo y limpia pending
        val previousExpiredMs = t0 - 130L * MILLIS_PER_DAY
        store.state = store.state.copy(lastReviewAttemptMs = previousExpiredMs)
        coordinator.evaluateAutomatic(::normalHostUi) { ReviewLaunchResult.QuotaSkipped }
        assertEquals(previousExpiredMs, store.state.lastReviewAttemptMs)
        assertNull(store.state.pendingReviewAttemptMs)
        assertEquals(0, store.commitReviewCalls)
        assertFalse(InAppTelemetryEvent.REVIEW_ATTEMPTED in events)

        // Gateway disponible y launchReview devuelve Launched -> commit atómico, limpia pending y emite REVIEW_ATTEMPTED
        store.state = store.state.copy(lastReviewAttemptMs = null)
        reviewOutcome = ReviewLaunchResult.Launched
        coordinator.onNewForegroundSession()
        coordinator.evaluateAutomatic(::normalHostUi) { reviewOutcome }
        assertEquals(t0, store.state.lastReviewAttemptMs)
        assertNull(store.state.pendingReviewAttemptMs)
        assertEquals(1, store.commitReviewCalls)
        assertEquals(1, events.count { it == InAppTelemetryEvent.REVIEW_ATTEMPTED })

        // Antes de 120 días -> bloqueado por cooldown
        val callsBeforeCooldownCheck = store.reserveReviewCalls
        now = t0 + 119L * MILLIS_PER_DAY
        coordinator.onNewForegroundSession()
        coordinator.evaluateAutomatic(::normalHostUi) { ReviewLaunchResult.Launched }
        assertEquals(callsBeforeCooldownCheck, store.reserveReviewCalls)

        // A los 120 días exactos -> lanzado con éxito conserva nueva marca y emite REVIEW_ATTEMPTED
        now = t0 + 120L * MILLIS_PER_DAY
        coordinator.onNewForegroundSession()
        coordinator.evaluateAutomatic(::normalHostUi) { ReviewLaunchResult.Launched }
        assertEquals(callsBeforeCooldownCheck + 1, store.reserveReviewCalls)
        assertEquals(now, store.state.lastReviewAttemptMs)
        assertNull(store.state.pendingReviewAttemptMs)
        assertEquals(2, events.count { it == InAppTelemetryEvent.REVIEW_ATTEMPTED })
    }

    @Test
    fun peticionesManualesFuncionanEnSettingsInclusoTrasGastarCupoAutomatico() = runTest {
        val store = FakeInAppMessageStore(
            initial = InAppPersistedState(lastSeenVersionCode = 5, lastWhatsNewVersionCode = 5),
        )
        val ann = announcement("a1")
        val coordinator = InAppMessageCoordinator(
            store = store,
            installMetadataReader = { InstallMetadataSnapshot(5, 100L, 100L) },
            currentVersionCodeProvider = { 5 },
            configProvider = { InAppMessagingConfig(announcement = ann) },
            nowMs = { t0 },
            isReviewAvailable = { false },
        )
        coordinator.evaluateAutomatic(::normalHostUi) { ReviewLaunchResult.Unavailable }
        assertEquals(InAppPresentation.Announcement(ann), coordinator.activeShowing.value?.presentation)
        coordinator.dismissActive()

        // Ruta != HOME y cupo automático gastado: peticiones manuales funcionan sin restricciones
        coordinator.requestManual(ManualInAppRequest.WhatsNew)
        assertEquals(InAppPresentation.WhatsNew(versionCode = 5, manual = true), coordinator.activeShowing.value?.presentation)
        coordinator.dismissActive()

        coordinator.requestManual(ManualInAppRequest.RecommendPrompt)
        assertEquals(InAppPresentation.RecommendPrompt, coordinator.activeShowing.value?.presentation)
    }

    @Test
    fun confirmarImpresionUnaSolaVezAnteRotacionYReconstruccion() {
        val store = FakeInAppMessageStore()
        val events = mutableListOf<InAppTelemetryEvent>()
        val coordinator = InAppMessageCoordinator(
            store = store,
            installMetadataReader = { InstallMetadataSnapshot(5, 100L, 100L) },
            currentVersionCodeProvider = { 5 },
            configProvider = { InAppMessagingConfig() },
            nowMs = { t0 },
            isReviewAvailable = { false },
            onEvent = { events += it },
        )
        coordinator.requestManual(ManualInAppRequest.WhatsNew)
        val shown = coordinator.activeShowing.value!!
        coordinator.confirmImpression(shown)
        coordinator.confirmImpression(shown) // rotación/cambio de idioma
        assertEquals(1, events.count { it == InAppTelemetryEvent.IN_APP_SHOWN })
    }

    @Test
    fun cancelacionTrasReservaPendienteLimpiaYNoQuemaCooldownDeReview() = runTest {
        val eligibleState = InAppPersistedState(
            lastSeenVersionCode = 5,
            lastWhatsNewVersionCode = 5,
            activeArrivalDayKeys = setOf("2026-12-01", "2026-12-02", "2026-12-03"),
        )
        val cfg = InAppMessagingConfig(
            whatsNew = WhatsNewConfig(enabled = false),
            review = ReviewPromptConfig(enabled = true, minDistinctDays = 3, cooldownDays = 120),
        )

        // Caso A: el store persiste pendingReviewAttemptMs y justo al regresar sufre CancellationException
        val backingA = FakeInAppMessageStore(initial = eligibleState)
        var throwCancelAfterWrite = true
        val storeA = object : InAppMessageStore by backingA {
            override suspend fun reserveReviewAttempt(attemptEpochMs: Long): Boolean {
                val ok = backingA.reserveReviewAttempt(attemptEpochMs)
                if (throwCancelAfterWrite) {
                    throw CancellationException("cancelled right after pending commit")
                }
                return ok
            }
        }
        val eventsA = mutableListOf<InAppTelemetryEvent>()
        var launchesA = 0
        val coordA = InAppMessageCoordinator(
            store = storeA,
            installMetadataReader = { InstallMetadataSnapshot(5, 100L, 100L) },
            currentVersionCodeProvider = { 5 },
            configProvider = { cfg },
            nowMs = { t0 },
            isReviewAvailable = { true },
            onEvent = eventsA::add,
        )
        var caughtCancel = false
        try {
            coordA.evaluateAutomatic(::normalHostUi) {
                launchesA++
                ReviewLaunchResult.Launched
            }
        } catch (_: CancellationException) {
            caughtCancel = true
        }
        assertTrue(caughtCancel)
        assertEquals(0, launchesA)
        assertNull(backingA.state.lastReviewAttemptMs)
        assertNull(backingA.state.pendingReviewAttemptMs)
        assertTrue(eventsA.isEmpty())

        throwCancelAfterWrite = false
        coordA.evaluateAutomatic(::normalHostUi) {
            launchesA++
            ReviewLaunchResult.Launched
        }
        assertEquals(1, launchesA)
        assertEquals(t0, backingA.state.lastReviewAttemptMs)
        assertNull(backingA.state.pendingReviewAttemptMs)
        assertEquals(listOf(InAppTelemetryEvent.REVIEW_ATTEMPTED), eventsA)

        // Caso B: corrutina cancelada externamente mientras reserva está en curso antes de lanzar review
        val backingB = FakeInAppMessageStore(initial = eligibleState)
        val insideReserve = CompletableDeferred<Unit>()
        val releaseReserve = CompletableDeferred<Unit>()
        val storeB = object : InAppMessageStore by backingB {
            override suspend fun reserveReviewAttempt(attemptEpochMs: Long): Boolean {
                val ok = backingB.reserveReviewAttempt(attemptEpochMs)
                insideReserve.complete(Unit)
                releaseReserve.await()
                return ok
            }
        }
        val eventsB = mutableListOf<InAppTelemetryEvent>()
        var launchesB = 0
        val coordB = InAppMessageCoordinator(
            store = storeB,
            installMetadataReader = { InstallMetadataSnapshot(5, 100L, 100L) },
            currentVersionCodeProvider = { 5 },
            configProvider = { cfg },
            nowMs = { t0 },
            isReviewAvailable = { true },
            onEvent = eventsB::add,
        )
        val job = launch(start = CoroutineStart.UNDISPATCHED) {
            coordB.evaluateAutomatic(::normalHostUi) {
                launchesB++
                ReviewLaunchResult.Launched
            }
        }
        insideReserve.await()
        job.cancel()
        releaseReserve.complete(Unit)
        job.join()

        assertEquals(0, launchesB)
        assertNull(backingB.state.lastReviewAttemptMs)
        assertNull(backingB.state.pendingReviewAttemptMs)
        assertTrue(eventsB.isEmpty())
    }

    @Test
    fun falloAlLimpiarReservaPendienteNoImponeCooldownEnReintentoNiTrasReinicio() = runTest {
        val cfg = InAppMessagingConfig(
            whatsNew = WhatsNewConfig(enabled = false),
            review = ReviewPromptConfig(enabled = true, minDistinctDays = 3, cooldownDays = 120),
        )
        val outcomes = mutableListOf(
            { ReviewLaunchResult.Unavailable },
            { error("play review crash") },
            { throw CancellationException("cancelled in launch") },
        )
        for (launchBlock in outcomes) {
            val store = FakeInAppMessageStore(
                initial = InAppPersistedState(
                    lastSeenVersionCode = 5,
                    lastWhatsNewVersionCode = 5,
                    activeArrivalDayKeys = setOf("2026-12-01", "2026-12-02", "2026-12-03"),
                ),
                failClearPendingReview = true,
            )
            val events = mutableListOf<InAppTelemetryEvent>()
            val coord1 = InAppMessageCoordinator(
                store = store,
                installMetadataReader = { InstallMetadataSnapshot(5, 100L, 100L) },
                currentVersionCodeProvider = { 5 },
                configProvider = { cfg },
                nowMs = { t0 },
                isReviewAvailable = { true },
                onEvent = events::add,
            )
            try {
                coord1.evaluateAutomatic(::normalHostUi) { launchBlock() }
            } catch (_: CancellationException) {
            }
            assertNull(store.state.lastReviewAttemptMs)
            assertEquals(t0, store.state.pendingReviewAttemptMs)
            assertTrue(events.isEmpty())

            // Reintento en el mismo coordinador aunque clearPendingReviewAttempt siga fallando
            var secondLaunches = 0
            coord1.evaluateAutomatic(::normalHostUi) {
                secondLaunches++
                ReviewLaunchResult.Unavailable
            }
            assertEquals(1, secondLaunches)
            assertNull(store.state.lastReviewAttemptMs)
            assertTrue(events.isEmpty())

            // Nuevo coordinador simulando reinicio de proceso sobre el mismo almacén, ahora ya recuperable
            store.failClearPendingReview = false
            var restartedLaunches = 0
            val restartedCoord = InAppMessageCoordinator(
                store = store,
                installMetadataReader = { InstallMetadataSnapshot(5, 100L, 100L) },
                currentVersionCodeProvider = { 5 },
                configProvider = { cfg },
                nowMs = { t0 + 1_000L },
                isReviewAvailable = { true },
                onEvent = events::add,
            )
            restartedCoord.evaluateAutomatic(::normalHostUi) {
                restartedLaunches++
                ReviewLaunchResult.Launched
            }
            assertEquals(1, restartedLaunches)
            assertEquals(t0 + 1_000L, store.state.lastReviewAttemptMs)
            assertNull(store.state.pendingReviewAttemptMs)
            assertEquals(listOf(InAppTelemetryEvent.REVIEW_ATTEMPTED), events)
        }
    }

    @Test
    fun falloDeReservaPendienteNoLanzaReviewYReintentoDeCommitEvitaDobleLanzamiento() = runTest {
        val cfg = InAppMessagingConfig(
            whatsNew = WhatsNewConfig(enabled = false),
            review = ReviewPromptConfig(enabled = true, minDistinctDays = 3, cooldownDays = 120),
        )
        // 1. reserveReviewAttempt devuelve false -> no lanza review
        val failReserveStore = FakeInAppMessageStore(
            initial = InAppPersistedState(
                lastSeenVersionCode = 5,
                lastWhatsNewVersionCode = 5,
                activeArrivalDayKeys = setOf("2026-12-01", "2026-12-02", "2026-12-03"),
            ),
            failCandidateReservations = true,
        )
        var launches = 0
        val events = mutableListOf<InAppTelemetryEvent>()
        val coordFailReserve = InAppMessageCoordinator(
            store = failReserveStore,
            installMetadataReader = { InstallMetadataSnapshot(5, 100L, 100L) },
            currentVersionCodeProvider = { 5 },
            configProvider = { cfg },
            nowMs = { t0 },
            isReviewAvailable = { true },
            onEvent = events::add,
        )
        coordFailReserve.evaluateAutomatic(::normalHostUi) {
            launches++
            ReviewLaunchResult.Launched
        }
        assertEquals(0, launches)
        assertNull(failReserveStore.state.lastReviewAttemptMs)
        assertNull(failReserveStore.state.pendingReviewAttemptMs)
        assertTrue(events.isEmpty())

        // 2. Launched cuando commitReviewAttempt falla inicialmente -> reintenta commit sin relanzar
        val commitRetryStore = FakeInAppMessageStore(
            initial = InAppPersistedState(
                lastSeenVersionCode = 5,
                lastWhatsNewVersionCode = 5,
                activeArrivalDayKeys = setOf("2026-12-01", "2026-12-02", "2026-12-03"),
            ),
            failCommitReview = true,
        )
        val coordRetry = InAppMessageCoordinator(
            store = commitRetryStore,
            installMetadataReader = { InstallMetadataSnapshot(5, 100L, 100L) },
            currentVersionCodeProvider = { 5 },
            configProvider = { cfg },
            nowMs = { t0 },
            isReviewAvailable = { true },
            onEvent = events::add,
        )
        coordRetry.evaluateAutomatic(::normalHostUi) {
            launches++
            ReviewLaunchResult.Launched
        }
        assertEquals(1, launches)
        assertNull(commitRetryStore.state.lastReviewAttemptMs)
        assertEquals(listOf(InAppTelemetryEvent.REVIEW_ATTEMPTED), events)

        // Recupera escritura en nueva sesión: completa commit pendiente sin volver a lanzar review
        commitRetryStore.failCommitReview = false
        coordRetry.onNewForegroundSession()
        coordRetry.evaluateAutomatic(::normalHostUi) {
            launches++
            ReviewLaunchResult.Launched
        }
        assertEquals(1, launches)
        assertEquals(t0, commitRetryStore.state.lastReviewAttemptMs)
        assertNull(commitRetryStore.state.pendingReviewAttemptMs)
    }

    @Test
    fun callbacksObsoletosDeAccionYCierreNuncaAfectanAPresentacionNuevaNiDescartanDosVeces() = runTest {
        val ann = announcement("cta-stale", startMs = t0 - 1_000L, endMs = t0 + 10_000L, dest = InAppActionDestination.ALERTS)
        var now = t0
        val events = mutableListOf<InAppTelemetryEvent>()
        val coordinator = InAppMessageCoordinator(
            store = FakeInAppMessageStore(
                initial = InAppPersistedState(lastSeenVersionCode = 5, lastWhatsNewVersionCode = 5),
            ),
            installMetadataReader = { InstallMetadataSnapshot(5, 100L, 100L) },
            currentVersionCodeProvider = { 5 },
            configProvider = { InAppMessagingConfig(announcement = ann) },
            nowMs = { now },
            isReviewAvailable = { false },
            onEvent = events::add,
        )

        // 1. Entrada externa cierra automático -> callback guardado de CTA devuelve false
        coordinator.evaluateAutomatic(::normalHostUi) { ReviewLaunchResult.Unavailable }
        val savedAnn = coordinator.activeShowing.value!!
        coordinator.dismissAutomaticIfExternalEntry()
        assertNull(coordinator.activeShowing.value)
        assertFalse(coordinator.tryConfirmAction(savedAnn))
        assertTrue(events.isEmpty())

        // 2. Doble toque sobre CTA solo acepta el primero y emite 1 descarte
        coordinator.requestManual(ManualInAppRequest.WhatsNew)
        val whatsNew = coordinator.activeShowing.value!!
        assertTrue(coordinator.tryConfirmAction(whatsNew))
        assertFalse(coordinator.tryConfirmAction(whatsNew))
        assertEquals(listOf(InAppTelemetryEvent.IN_APP_DISMISSED), events)

        // 3. Si caduca antes del CTA, tryConfirmAction limpia mediante CAS, emite descarte y devuelve false
        events.clear()
        val expCfg = InAppMessagingConfig(announcement = ann)
        val expCoord = InAppMessageCoordinator(
            store = FakeInAppMessageStore(
                initial = InAppPersistedState(lastSeenVersionCode = 5, lastWhatsNewVersionCode = 5),
            ),
            installMetadataReader = { InstallMetadataSnapshot(5, 100L, 100L) },
            currentVersionCodeProvider = { 5 },
            configProvider = { expCfg },
            nowMs = { now },
            isReviewAvailable = { false },
            onEvent = events::add,
        )
        expCoord.evaluateAutomatic(::normalHostUi) { ReviewLaunchResult.Unavailable }
        val activeAnn = expCoord.activeShowing.value!!
        now = t0 + 10_000L
        assertFalse(expCoord.tryConfirmAction(activeAnn))
        assertNull(expCoord.activeShowing.value)
        assertEquals(listOf(InAppTelemetryEvent.IN_APP_DISMISSED), events)

        // 4. Reemplazo por presentación nueva: ni tryConfirmAction ni dismiss con la antigua afectan a la nueva
        events.clear()
        coordinator.requestManual(ManualInAppRequest.WhatsNew)
        val oldShowing = coordinator.activeShowing.value!!
        coordinator.requestManual(ManualInAppRequest.RecommendPrompt)
        val replacement = coordinator.activeShowing.value!!
        assertEquals(InAppPresentation.RecommendPrompt, replacement.presentation)

        assertFalse(coordinator.tryConfirmAction(oldShowing))
        assertFalse(coordinator.dismiss(oldShowing))
        assertEquals(replacement, coordinator.activeShowing.value)
        assertTrue(events.isEmpty())

        assertTrue(coordinator.dismiss(replacement))
        assertFalse(coordinator.dismiss(replacement))
        assertNull(coordinator.activeShowing.value)
        assertEquals(listOf(InAppTelemetryEvent.IN_APP_DISMISSED), events)
    }

    @Test
    fun cancelacionDuranteRevalidacionPostReservaNoLanzaReviewNiConsumeCooldown() = runTest {
        val eligibleState = InAppPersistedState(
            lastSeenVersionCode = 5,
            lastWhatsNewVersionCode = 5,
            activeArrivalDayKeys = setOf("2026-12-01", "2026-12-02", "2026-12-03"),
        )
        val enabledCfg = InAppMessagingConfig(
            whatsNew = WhatsNewConfig(enabled = false),
            review = ReviewPromptConfig(enabled = true, minDistinctDays = 3, cooldownDays = 120),
        )

        suspend fun assertPostReserveCancelCleansUp(cancelStep: String) {
            val store = FakeInAppMessageStore(initial = eligibleState)
            val events = mutableListOf<InAppTelemetryEvent>()
            var launches = 0
            var armed = true
            lateinit var runningJob: Job

            val coordinator = InAppMessageCoordinator(
                store = store,
                installMetadataReader = { InstallMetadataSnapshot(5, 100L, 100L) },
                currentVersionCodeProvider = { 5 },
                configProvider = {
                    if (armed && cancelStep == "configProvider" && store.reserveReviewCalls > 0) {
                        runningJob.cancel()
                    }
                    enabledCfg
                },
                nowMs = { t0 },
                isReviewAvailable = {
                    if (armed && cancelStep == "isReviewAvailable" && store.reserveReviewCalls > 0) {
                        runningJob.cancel()
                    }
                    true
                },
                onEvent = events::add,
            )

            runningJob = launch(start = CoroutineStart.LAZY) {
                coordinator.evaluateAutomatic(
                    currentHostUi = {
                        if (armed && cancelStep == "currentHostUi" && store.reserveReviewCalls > 0) {
                            runningJob.cancel()
                        }
                        normalHostUi()
                    },
                ) {
                    launches++
                    ReviewLaunchResult.Launched
                }
            }
            runningJob.start()
            runningJob.join()

            assertEquals("Failed on step $cancelStep", 0, launches)
            assertEquals("Failed on step $cancelStep", 1, store.reserveReviewCalls)
            assertEquals("Failed on step $cancelStep", 1, store.clearPendingReviewCalls)
            assertNull("Failed on step $cancelStep", store.state.lastReviewAttemptMs)
            assertNull("Failed on step $cancelStep", store.state.pendingReviewAttemptMs)
            assertTrue("Failed on step $cancelStep", events.isEmpty())

            // Llamada posterior sin cancelación sí puede lanzar y confirmar cooldown
            armed = false
            coordinator.evaluateAutomatic(::normalHostUi) {
                launches++
                ReviewLaunchResult.Launched
            }
            assertEquals(1, launches)
            assertEquals(t0, store.state.lastReviewAttemptMs)
            assertNull(store.state.pendingReviewAttemptMs)
            assertEquals(listOf(InAppTelemetryEvent.REVIEW_ATTEMPTED), events)
        }

        assertPostReserveCancelCleansUp("currentHostUi")
        assertPostReserveCancelCleansUp("configProvider")
        assertPostReserveCancelCleansUp("isReviewAvailable")
    }

    @Test
    fun reaperturaDeMismoContenidoWhatsNewRechazaCallbacksDeAperturaAnterior() {
        val events = mutableListOf<InAppTelemetryEvent>()
        val coordinator = InAppMessageCoordinator(
            store = FakeInAppMessageStore(),
            installMetadataReader = { InstallMetadataSnapshot(5, 100L, 100L) },
            currentVersionCodeProvider = { 5 },
            configProvider = { InAppMessagingConfig() },
            nowMs = { t0 },
            isReviewAvailable = { false },
            onEvent = events::add,
        )

        coordinator.requestManual(ManualInAppRequest.WhatsNew)
        val showing1 = coordinator.activeShowing.value!!
        assertTrue(coordinator.dismiss(showing1))
        assertEquals(listOf(InAppTelemetryEvent.IN_APP_DISMISSED), events)
        events.clear()

        coordinator.requestManual(ManualInAppRequest.WhatsNew)
        val showing2 = coordinator.activeShowing.value!!
        assertNotEquals(showing1.id, showing2.id)
        assertEquals(showing1.presentation, showing2.presentation)

        assertFalse(coordinator.tryConfirmAction(showing1))
        assertFalse(coordinator.dismiss(showing1))
        assertEquals(showing2, coordinator.activeShowing.value)
        assertTrue(events.isEmpty())
    }

    @Test
    fun reaperturaDeSingletonRecommendPromptRechazaCallbacksEImpresionObsoletos() {
        val events = mutableListOf<InAppTelemetryEvent>()
        val coordinator = InAppMessageCoordinator(
            store = FakeInAppMessageStore(),
            installMetadataReader = { InstallMetadataSnapshot(5, 100L, 100L) },
            currentVersionCodeProvider = { 5 },
            configProvider = { InAppMessagingConfig() },
            nowMs = { t0 },
            isReviewAvailable = { false },
            onEvent = events::add,
        )

        coordinator.requestManual(ManualInAppRequest.RecommendPrompt)
        val showing1 = coordinator.activeShowing.value!!
        coordinator.confirmImpression(showing1)
        assertTrue(coordinator.dismiss(showing1))
        events.clear()

        coordinator.requestManual(ManualInAppRequest.RecommendPrompt)
        val showing2 = coordinator.activeShowing.value!!
        assertNotEquals(showing1.id, showing2.id)

        assertFalse(coordinator.dismiss(showing1))
        assertFalse(coordinator.tryConfirmAction(showing1))
        coordinator.confirmImpression(showing1)
        assertEquals(showing2, coordinator.activeShowing.value)
        assertTrue(events.isEmpty())

        coordinator.confirmImpression(showing2)
        assertEquals(listOf(InAppTelemetryEvent.IN_APP_SHOWN), events)
    }

    @Test
    fun reemplazoABARechazaCallbacksDeAperturasPreviasYConservaLaTercera() {
        val events = mutableListOf<InAppTelemetryEvent>()
        val coordinator = InAppMessageCoordinator(
            store = FakeInAppMessageStore(),
            installMetadataReader = { InstallMetadataSnapshot(5, 100L, 100L) },
            currentVersionCodeProvider = { 5 },
            configProvider = { InAppMessagingConfig() },
            nowMs = { t0 },
            isReviewAvailable = { false },
            onEvent = events::add,
        )

        coordinator.requestManual(ManualInAppRequest.WhatsNew)
        val showing1 = coordinator.activeShowing.value!!
        coordinator.requestManual(ManualInAppRequest.RecommendPrompt)
        val showing2 = coordinator.activeShowing.value!!
        coordinator.requestManual(ManualInAppRequest.WhatsNew)
        val showing3 = coordinator.activeShowing.value!!

        assertTrue(showing1.id < showing2.id && showing2.id < showing3.id)
        assertEquals(showing1.presentation, showing3.presentation)

        assertFalse(coordinator.tryConfirmAction(showing1))
        assertFalse(coordinator.dismiss(showing1))
        assertFalse(coordinator.tryConfirmAction(showing2))
        assertFalse(coordinator.dismiss(showing2))
        assertEquals(showing3, coordinator.activeShowing.value)
        assertTrue(events.isEmpty())

        assertTrue(coordinator.dismiss(showing3))
        assertNull(coordinator.activeShowing.value)
        assertEquals(listOf(InAppTelemetryEvent.IN_APP_DISMISSED), events)
    }

    @Test
    fun confirmacionSincronaEnColectorDuranteLaPublicacionNoSeBorraNiDuplicaImpresion() = runTest {
        val events = mutableListOf<InAppTelemetryEvent>()
        val ann = announcement("sync-collector")
        val coordinator = InAppMessageCoordinator(
            store = FakeInAppMessageStore(
                initial = InAppPersistedState(lastSeenVersionCode = 5, lastWhatsNewVersionCode = 5),
            ),
            installMetadataReader = { InstallMetadataSnapshot(5, 100L, 100L) },
            currentVersionCodeProvider = { 5 },
            configProvider = { InAppMessagingConfig(announcement = ann) },
            nowMs = { t0 },
            isReviewAvailable = { false },
            onEvent = events::add,
        )
        val observed = mutableListOf<InAppShowing?>()
        val shownSeenByCollector = mutableListOf<Int>()
        // Colector síncrono (sin despacho): confirma la impresión dentro de la propia publicación.
        val collector = launch(UnconfinedTestDispatcher(testScheduler)) {
            coordinator.activeShowing.collect { showing ->
                observed += showing
                if (showing != null) {
                    coordinator.confirmImpression(showing)
                    shownSeenByCollector += events.count { it == InAppTelemetryEvent.IN_APP_SHOWN }
                }
            }
        }

        // Ruta automática: la confirmación hecha durante la publicación no se borra después.
        coordinator.evaluateAutomatic(::normalHostUi) { ReviewLaunchResult.Unavailable }
        val automatic = coordinator.activeShowing.value!!
        assertEquals(InAppPresentation.Announcement(ann), automatic.presentation)
        assertEquals(listOf(1), shownSeenByCollector)
        coordinator.confirmImpression(automatic)
        coordinator.confirmImpression(automatic)
        assertEquals(1, events.count { it == InAppTelemetryEvent.IN_APP_SHOWN })
        // Confirmar no provoca reemisiones espurias de activeShowing.
        assertEquals(listOf(null, automatic), observed)
        assertTrue(coordinator.dismiss(automatic))

        // Ruta manual: mismo contrato.
        coordinator.requestManual(ManualInAppRequest.WhatsNew)
        val manual = coordinator.activeShowing.value!!
        assertNotEquals(automatic.id, manual.id)
        assertEquals(listOf(1, 2), shownSeenByCollector)
        coordinator.confirmImpression(manual)
        coordinator.confirmImpression(manual)
        assertEquals(2, events.count { it == InAppTelemetryEvent.IN_APP_SHOWN })
        assertEquals(listOf(null, automatic, null, manual), observed)

        collector.cancel()
    }

    @Test
    fun confirmacionObsoletaEnVueloNoCorrompeLaImpresionDeLaAperturaQueLaReemplaza() {
        val events = mutableListOf<InAppTelemetryEvent>()
        var interleave: (() -> Unit)? = null
        lateinit var coordinator: InAppMessageCoordinator
        coordinator = InAppMessageCoordinator(
            store = FakeInAppMessageStore(),
            installMetadataReader = { InstallMetadataSnapshot(5, 100L, 100L) },
            currentVersionCodeProvider = { 5 },
            configProvider = { InAppMessagingConfig() },
            nowMs = {
                // El callback obsoleto de #1 ya pasó la comprobación inicial: aquí se intercala #2.
                val pending = interleave
                interleave = null
                pending?.invoke()
                t0
            },
            isReviewAvailable = { false },
            onEvent = events::add,
        )

        coordinator.requestManual(ManualInAppRequest.WhatsNew)
        val showing1 = coordinator.activeShowing.value!!
        lateinit var showing2: InAppShowing
        interleave = {
            coordinator.requestManual(ManualInAppRequest.RecommendPrompt)
            showing2 = coordinator.activeShowing.value!!
            coordinator.confirmImpression(showing2)
        }
        coordinator.confirmImpression(showing1)

        assertNotEquals(showing1.id, showing2.id)
        assertEquals(showing2, coordinator.activeShowing.value)
        assertEquals(listOf(InAppTelemetryEvent.IN_APP_SHOWN), events)

        // Ni el callback obsoleto repetido ni nuevas confirmaciones de #2 duplican la impresión.
        coordinator.confirmImpression(showing1)
        coordinator.confirmImpression(showing2)
        coordinator.confirmImpression(showing2)
        assertEquals(listOf(InAppTelemetryEvent.IN_APP_SHOWN), events)
        assertEquals(showing2, coordinator.activeShowing.value)
    }

    @Test
    fun estresMultihiloDeConfirmacionObsoletaFrenteAReemplazoMantieneUnaImpresionPorApertura() {
        repeat(STRESS_ITERATIONS) { iteration ->
            val shownByThread = ConcurrentLinkedQueue<String>()
            val coordinator = InAppMessageCoordinator(
                store = FakeInAppMessageStore(),
                installMetadataReader = { InstallMetadataSnapshot(5, 100L, 100L) },
                currentVersionCodeProvider = { 5 },
                configProvider = { InAppMessagingConfig() },
                nowMs = { t0 },
                isReviewAvailable = { false },
                onEvent = { event ->
                    if (event == InAppTelemetryEvent.IN_APP_SHOWN) {
                        shownByThread += Thread.currentThread().name
                    }
                },
            )
            coordinator.requestManual(ManualInAppRequest.WhatsNew)
            val showing1 = coordinator.activeShowing.value!!
            val start = CountDownLatch(1)
            var showing2: InAppShowing? = null
            val stale = thread(name = STALE_THREAD) {
                start.await()
                repeat(STRESS_CALLS_PER_THREAD) { coordinator.confirmImpression(showing1) }
            }
            val replacer = thread(name = REPLACER_THREAD) {
                start.await()
                coordinator.requestManual(ManualInAppRequest.RecommendPrompt)
                val replacement = coordinator.activeShowing.value!!
                showing2 = replacement
                repeat(STRESS_CALLS_PER_THREAD) { coordinator.confirmImpression(replacement) }
            }
            start.countDown()
            stale.join()
            replacer.join()

            val replacement = showing2!!
            coordinator.confirmImpression(showing1)
            coordinator.confirmImpression(replacement)
            assertEquals("iteración $iteration", replacement, coordinator.activeShowing.value)
            assertEquals("iteración $iteration", 1, shownByThread.count { it == REPLACER_THREAD })
            assertTrue("iteración $iteration", shownByThread.count { it == STALE_THREAD } <= 1)
            assertEquals("iteración $iteration", 0, shownByThread.count { it != REPLACER_THREAD && it != STALE_THREAD })
        }
    }

    private class DeterministicInterleaveGate(
        private val workerName: String,
    ) {
        private val entered = CountDownLatch(1)
        private val release = CountDownLatch(1)
        private val paused = AtomicBoolean(false)
        private val workerThread = AtomicReference<Thread?>()
        private val workerFailure = AtomicReference<Throwable?>()

        fun onWorkerA(): Boolean = Thread.currentThread() === workerThread.get()

        fun pauseOnce() {
            if (!paused.compareAndSet(false, true)) return
            entered.countDown()
            assertTrue(
                "Timeout esperando a que B libere la barrera ($workerName)",
                release.await(GATE_TIMEOUT_SECONDS, TimeUnit.SECONDS),
            )
        }

        fun run(workerA: () -> Unit, workerB: () -> Unit) {
            val threadA = thread(start = false, name = workerName, isDaemon = true) {
                try {
                    workerA()
                } catch (failure: Throwable) {
                    workerFailure.set(failure)
                } finally {
                    entered.countDown()
                }
            }
            workerThread.set(threadA)
            threadA.start()
            try {
                assertTrue(
                    "Timeout esperando a que A alcance el punto de intercalado ($workerName)",
                    entered.await(GATE_TIMEOUT_SECONDS, TimeUnit.SECONDS),
                )
                workerFailure.get()?.let { throw it }
                assertTrue(
                    "El hilo A ($workerName) terminó sin alcanzar el punto de intercalado",
                    paused.get(),
                )
                workerB()
            } finally {
                release.countDown()
                threadA.join(TimeUnit.SECONDS.toMillis(GATE_TIMEOUT_SECONDS))
            }
            assertFalse("El hilo A ($workerName) quedó bloqueado tras liberar la barrera", threadA.isAlive)
            workerFailure.get()?.let { throw it }
        }
    }

    private fun interceptMutableStateFlows(
        coordinator: InAppMessageCoordinator,
        predicate: (String) -> Boolean,
        around: (fieldName: String, method: Method, args: Array<out Any?>, invoke: () -> Any?) -> Any?,
    ): Int {
        var wrappedCount = 0
        coordinator.javaClass.declaredFields.forEach { field ->
            if (!MutableStateFlow::class.java.isAssignableFrom(field.type) || !predicate(field.name)) return@forEach
            field.isAccessible = true
            val original = field.get(coordinator)
            val proxy = Proxy.newProxyInstance(
                MutableStateFlow::class.java.classLoader,
                arrayOf(MutableStateFlow::class.java),
            ) { _, method, args ->
                val arguments = args ?: emptyArray()
                around(field.name, method, arguments) { method.invoke(original, *arguments) }
            }
            field.set(coordinator, proxy)
            wrappedCount++
        }
        return wrappedCount
    }

    @Test
    fun staleWriteGateReemplazoYCierreNoPermitenSobrescrituraObsoletaNiRegresionDeImpresion() = runTest {
        // Parte 1: STALE_WRITE_GATE determinista en las 4 combinaciones (manual/auto × reemplazo/cierre).
        // Intercepta el StateFlow observable mediante proxy de prueba (sin hooks en producción ni sleeps):
        // - En una proyección secundaria (setValue), pausa A tras leer #1 y antes de sobrescribir.
        // - En fuente única observable (compareAndSet), pausa A tras publicar #1 y verifica que tras
        //   el reemplazo o cierre de B, A nunca reescribe #1.
        for (automatic in listOf(false, true)) {
            for (replace in listOf(false, true)) {
                val events = Collections.synchronizedList(mutableListOf<InAppTelemetryEvent>())
                val ann = announcement("gate-proj-$automatic-$replace")
                val coordinator = InAppMessageCoordinator(
                    store = FakeInAppMessageStore(
                        initial = InAppPersistedState(lastSeenVersionCode = 5, lastWhatsNewVersionCode = 5),
                    ),
                    installMetadataReader = { InstallMetadataSnapshot(5, 100L, 100L) },
                    currentVersionCodeProvider = { 5 },
                    configProvider = { InAppMessagingConfig(announcement = ann) },
                    nowMs = { t0 },
                    isReviewAvailable = { false },
                    onEvent = { events += it },
                )
                val gate = DeterministicInterleaveGate(STALE_PUBLISHER_THREAD)
                val wrapped = interceptMutableStateFlows(
                    coordinator = coordinator,
                    predicate = { it == "_activeShowing" },
                ) { _, method, args, invoke ->
                    val proposesFirst = (args.lastOrNull() as? InAppShowing)?.id == 1L
                    if (method.name == "setValue" && proposesFirst && gate.onWorkerA()) {
                        gate.pauseOnce()
                    }
                    val result = invoke()
                    if (method.name == "compareAndSet" && proposesFirst && gate.onWorkerA() && result == true) {
                        gate.pauseOnce()
                    }
                    result
                }
                assertEquals(1, wrapped)

                val history = ConcurrentLinkedQueue<String>()
                val collector = launch(Dispatchers.Unconfined) {
                    coordinator.activeShowing.collect { history.add(it?.id?.toString() ?: "null") }
                }
                lateinit var winner: String
                try {
                    gate.run(
                        workerA = {
                            if (automatic) {
                                runBlocking {
                                    coordinator.evaluateAutomatic(::normalHostUi) { ReviewLaunchResult.Unavailable }
                                }
                            } else {
                                coordinator.requestManual(ManualInAppRequest.WhatsNew)
                            }
                        },
                        workerB = {
                            if (replace) {
                                coordinator.requestManual(ManualInAppRequest.RecommendPrompt)
                            } else {
                                coordinator.dismissActive()
                            }
                            winner = coordinator.activeShowing.value?.id?.toString() ?: "null"
                            assertEquals(
                                "STALE_WRITE_GATE (automatic=$automatic replace=$replace): estado tras B",
                                if (replace) "2" else "null",
                                winner,
                            )
                            history.add(CHECKPOINT_B_RETURN)
                        },
                    )
                } finally {
                    collector.cancel()
                }

                val fullHistory = history.toList()
                val lateEmissions = fullHistory.dropWhile { it != CHECKPOINT_B_RETURN }.drop(1)
                assertFalse(
                    "STALE_WRITE_GATE (automatic=$automatic replace=$replace): sobrescritura obsoleta con #1 tras B (historial=$fullHistory)",
                    "1" in lateEmissions,
                )
                assertEquals(
                    "STALE_WRITE_GATE (automatic=$automatic replace=$replace): estado final tras reanudar A (historial=$fullHistory)",
                    winner,
                    coordinator.activeShowing.value?.id?.toString() ?: "null",
                )
            }
        }

        // Parte 2: reemplazo y cierre síncrono reentrante durante la publicación (manual y automática)
        // más confirmación síncrona encadenada en colector sin reemisiones espurias.
        run {
            val events = Collections.synchronizedList(mutableListOf<InAppTelemetryEvent>())
            val ann = announcement("gate-reentrant-replace")
            val coordinator = InAppMessageCoordinator(
                store = FakeInAppMessageStore(
                    initial = InAppPersistedState(lastSeenVersionCode = 5, lastWhatsNewVersionCode = 5),
                ),
                installMetadataReader = { InstallMetadataSnapshot(5, 100L, 100L) },
                currentVersionCodeProvider = { 5 },
                configProvider = { InAppMessagingConfig(announcement = ann) },
                nowMs = { t0 },
                isReviewAvailable = { false },
                onEvent = { events += it },
            )
            val observed = Collections.synchronizedList(mutableListOf<InAppShowing?>())
            var triggeredManualReplacement = false
            var triggeredAutoReplacement = false
            lateinit var firstManual: InAppShowing
            lateinit var replacementAfterManual: InAppShowing
            lateinit var firstAuto: InAppShowing
            lateinit var replacementAfterAuto: InAppShowing

            val collector = launch(Dispatchers.Unconfined) {
                coordinator.activeShowing.collect { showing ->
                    observed += showing
                    if (showing != null && showing.presentation is InAppPresentation.WhatsNew && !triggeredManualReplacement) {
                        triggeredManualReplacement = true
                        firstManual = showing
                        coordinator.requestManual(ManualInAppRequest.RecommendPrompt)
                        replacementAfterManual = coordinator.activeShowing.value!!
                        coordinator.confirmImpression(replacementAfterManual)
                    } else if (showing != null && showing.presentation is InAppPresentation.Announcement && !triggeredAutoReplacement) {
                        triggeredAutoReplacement = true
                        firstAuto = showing
                        coordinator.requestManual(ManualInAppRequest.RecommendPrompt)
                        replacementAfterAuto = coordinator.activeShowing.value!!
                        coordinator.confirmImpression(replacementAfterAuto)
                    }
                }
            }

            coordinator.requestManual(ManualInAppRequest.WhatsNew)
            assertEquals(replacementAfterManual, coordinator.activeShowing.value)
            assertEquals(listOf(null, firstManual, replacementAfterManual), observed.toList())
            assertEquals(listOf(InAppTelemetryEvent.IN_APP_SHOWN), events.toList())
            assertFalse(coordinator.tryConfirmAction(firstManual))
            assertFalse(coordinator.dismiss(firstManual))
            coordinator.confirmImpression(firstManual)
            coordinator.confirmImpression(replacementAfterManual)
            assertEquals(replacementAfterManual, coordinator.activeShowing.value)
            assertEquals(listOf(InAppTelemetryEvent.IN_APP_SHOWN), events.toList())
            assertTrue(coordinator.dismiss(replacementAfterManual))
            assertNull(coordinator.activeShowing.value)

            events.clear()
            observed.clear()
            coordinator.evaluateAutomatic(::normalHostUi) { ReviewLaunchResult.Unavailable }
            assertEquals(replacementAfterAuto, coordinator.activeShowing.value)
            assertEquals(listOf(firstAuto, replacementAfterAuto), observed.toList())
            assertEquals(listOf(InAppTelemetryEvent.IN_APP_SHOWN), events.toList())
            assertFalse(coordinator.dismiss(firstAuto))
            coordinator.confirmImpression(firstAuto)
            assertTrue(coordinator.dismiss(replacementAfterAuto))
            assertNull(coordinator.activeShowing.value)
            assertEquals(listOf(InAppTelemetryEvent.IN_APP_SHOWN, InAppTelemetryEvent.IN_APP_DISMISSED), events.toList())

            collector.cancel()
        }

        run {
            val events = Collections.synchronizedList(mutableListOf<InAppTelemetryEvent>())
            val ann = announcement("gate-reentrant-close")
            val coordinator = InAppMessageCoordinator(
                store = FakeInAppMessageStore(
                    initial = InAppPersistedState(lastSeenVersionCode = 5, lastWhatsNewVersionCode = 5),
                ),
                installMetadataReader = { InstallMetadataSnapshot(5, 100L, 100L) },
                currentVersionCodeProvider = { 5 },
                configProvider = { InAppMessagingConfig(announcement = ann) },
                nowMs = { t0 },
                isReviewAvailable = { false },
                onEvent = { events += it },
            )
            val observed = Collections.synchronizedList(mutableListOf<InAppShowing?>())
            var manualShowing: InAppShowing? = null
            var autoShowing: InAppShowing? = null
            val collector = launch(Dispatchers.Unconfined) {
                coordinator.activeShowing.collect { showing ->
                    observed += showing
                    when (showing?.presentation) {
                        is InAppPresentation.WhatsNew -> {
                            manualShowing = showing
                            coordinator.dismiss(showing)
                        }
                        is InAppPresentation.Announcement -> {
                            autoShowing = showing
                            coordinator.dismissActive()
                        }
                        else -> Unit
                    }
                }
            }

            coordinator.requestManual(ManualInAppRequest.WhatsNew)
            val closedManual = manualShowing!!
            assertNull(coordinator.activeShowing.value)
            assertEquals(listOf(null, closedManual, null), observed.toList())
            coordinator.confirmImpression(closedManual)
            assertEquals(listOf(InAppTelemetryEvent.IN_APP_DISMISSED), events.toList())

            events.clear()
            observed.clear()
            coordinator.evaluateAutomatic(::normalHostUi) { ReviewLaunchResult.Unavailable }
            val closedAuto = autoShowing!!
            assertNull(coordinator.activeShowing.value)
            assertEquals(listOf(closedAuto, null), observed.toList())
            coordinator.confirmImpression(closedAuto)
            assertEquals(listOf(InAppTelemetryEvent.IN_APP_DISMISSED), events.toList())

            collector.cancel()
        }

        run {
            val events = Collections.synchronizedList(mutableListOf<InAppTelemetryEvent>())
            val ann = announcement("gate-sync-chain")
            val coordinator = InAppMessageCoordinator(
                store = FakeInAppMessageStore(
                    initial = InAppPersistedState(lastSeenVersionCode = 5, lastWhatsNewVersionCode = 5),
                ),
                installMetadataReader = { InstallMetadataSnapshot(5, 100L, 100L) },
                currentVersionCodeProvider = { 5 },
                configProvider = { InAppMessagingConfig(announcement = ann) },
                nowMs = { t0 },
                isReviewAvailable = { false },
                onEvent = { events += it },
            )
            val observed = Collections.synchronizedList(mutableListOf<InAppShowing?>())
            val collector = launch(Dispatchers.Unconfined) {
                coordinator.activeShowing.collect { showing ->
                    observed += showing
                    if (showing != null) {
                        coordinator.confirmImpression(showing)
                    }
                }
            }

            coordinator.evaluateAutomatic(::normalHostUi) { ReviewLaunchResult.Unavailable }
            val s1 = coordinator.activeShowing.value!!
            coordinator.requestManual(ManualInAppRequest.WhatsNew)
            val s2 = coordinator.activeShowing.value!!
            coordinator.requestManual(ManualInAppRequest.RecommendPrompt)
            val s3 = coordinator.activeShowing.value!!
            assertTrue(coordinator.dismiss(s3))
            collector.cancel()

            assertEquals(listOf(null, s1, s2, s3, null), observed.toList())
            assertEquals(3, events.count { it == InAppTelemetryEvent.IN_APP_SHOWN })
            assertEquals(1, events.count { it == InAppTelemetryEvent.IN_APP_DISMISSED })

            listOf(s1, s2, s3).forEach { stale ->
                coordinator.confirmImpression(stale)
                assertFalse(coordinator.tryConfirmAction(stale))
                assertFalse(coordinator.dismiss(stale))
            }
            assertNull(coordinator.activeShowing.value)
            assertEquals(3, events.count { it == InAppTelemetryEvent.IN_APP_SHOWN })
            assertEquals(1, events.count { it == InAppTelemetryEvent.IN_APP_DISMISSED })
        }
    }

    @Test
    fun confirmacionDeImpresionNoSePierdeAnteSegundaConfirmacionYCierreOReemplazoTrasCas() = runTest {
        // Regresión determinista (manual/auto × reemplazo/cierre) sin sleeps:
        // A gana el CAS de impresión y se pausa antes de emitir IN_APP_SHOWN; mientras #1 sigue
        // activa y vigente, una segunda confirmImpression(#1) completa y luego B cierra o reemplaza #1.
        // Al reanudar A debe haberse registrado exactamente 1 IN_APP_SHOWN para #1 (nunca 0 ni 2)
        // y sin corromper la confirmación posterior de #2 si hubo reemplazo.
        for (automatic in listOf(false, true)) {
            for (replace in listOf(false, true)) {
                val events = ConcurrentLinkedQueue<InAppTelemetryEvent>()
                val ann = announcement("gate-impr-$automatic-$replace")
                val coordinator = InAppMessageCoordinator(
                    store = FakeInAppMessageStore(
                        initial = InAppPersistedState(lastSeenVersionCode = 5, lastWhatsNewVersionCode = 5),
                    ),
                    installMetadataReader = { InstallMetadataSnapshot(5, 100L, 100L) },
                    currentVersionCodeProvider = { 5 },
                    configProvider = { InAppMessagingConfig(announcement = ann) },
                    nowMs = { t0 },
                    isReviewAvailable = { false },
                    onEvent = { events.add(it) },
                )
                if (automatic) {
                    coordinator.evaluateAutomatic(::normalHostUi) { ReviewLaunchResult.Unavailable }
                } else {
                    coordinator.requestManual(ManualInAppRequest.WhatsNew)
                }
                val showing1 = requireNotNull(coordinator.activeShowing.value)
                val gate = DeterministicInterleaveGate(IMPRESSION_CAS_THREAD)
                val wrapped = interceptMutableStateFlows(
                    coordinator = coordinator,
                    predicate = { it !in NON_IMPRESSION_FLOW_FIELDS },
                ) { _, method, _, invoke ->
                    val result = invoke()
                    if (method.name == "compareAndSet" && gate.onWorkerA() && result == true) {
                        gate.pauseOnce()
                    }
                    result
                }
                assertTrue("Debe interceptar el flujo de confirmación de impresión", wrapped >= 1)

                var showing2: InAppShowing? = null
                gate.run(
                    workerA = { coordinator.confirmImpression(showing1) },
                    workerB = {
                        assertEquals(showing1, coordinator.activeShowing.value)
                        coordinator.confirmImpression(showing1)
                        assertEquals(showing1, coordinator.activeShowing.value)
                        if (replace) {
                            coordinator.requestManual(ManualInAppRequest.RecommendPrompt)
                            showing2 = coordinator.activeShowing.value
                        } else {
                            assertTrue(coordinator.dismiss(showing1))
                        }
                    },
                )

                assertEquals(
                    "IMPRESSION_GATE (automatic=$automatic replace=$replace): la impresión confirmada de #1 no puede perderse (events=$events)",
                    1,
                    events.count { it == InAppTelemetryEvent.IN_APP_SHOWN },
                )

                // Callbacks obsoletos de #1 nunca duplican ni corrompen #2.
                coordinator.confirmImpression(showing1)
                assertEquals(1, events.count { it == InAppTelemetryEvent.IN_APP_SHOWN })
                if (replace) {
                    val replacement = requireNotNull(showing2)
                    assertEquals(replacement, coordinator.activeShowing.value)
                    coordinator.confirmImpression(replacement)
                    coordinator.confirmImpression(replacement)
                    assertEquals(2, events.count { it == InAppTelemetryEvent.IN_APP_SHOWN })
                } else {
                    assertNull(coordinator.activeShowing.value)
                    assertEquals(1, events.count { it == InAppTelemetryEvent.IN_APP_DISMISSED })
                }
            }
        }
    }

    private companion object {
        const val STRESS_ITERATIONS = 2_000
        const val STRESS_CALLS_PER_THREAD = 64
        const val GATE_TIMEOUT_SECONDS = 10L
        const val CHECKPOINT_B_RETURN = "B-return"
        const val STALE_THREAD = "inapp-confirmacion-obsoleta"
        const val REPLACER_THREAD = "inapp-reemplazo"
        const val STALE_PUBLISHER_THREAD = "inapp-stale-write-gate-a"
        const val IMPRESSION_CAS_THREAD = "inapp-impression-gate-a"
        val NON_IMPRESSION_FLOW_FIELDS = setOf(
            "showingSequence",
            "_activeShowing",
            "_stateVersion",
            "_sessionGeneration",
        )
    }
}
