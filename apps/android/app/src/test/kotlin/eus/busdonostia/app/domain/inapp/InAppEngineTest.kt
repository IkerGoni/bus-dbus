package eus.busdonostia.app.domain.inapp

import eus.busdonostia.app.domain.AnnouncementConfig
import eus.busdonostia.app.domain.InAppActionDestination
import eus.busdonostia.app.domain.InAppMessagingConfig
import eus.busdonostia.app.domain.LocalizedCopyEntry
import eus.busdonostia.app.domain.LocalizedInAppCopy
import eus.busdonostia.app.domain.ReviewPromptConfig
import eus.busdonostia.app.domain.WhatsNewConfig
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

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
        var throwOnWrite: Boolean = false,
    ) : InAppMessageStore {
        var state: InAppPersistedState = initial
        var reserveAnnouncementCalls: Int = 0
        var reserveWhatsNewCalls: Int = 0
        var reserveReviewCalls: Int = 0
        var restoreReviewCalls: Int = 0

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

        override suspend fun reserveReviewAttempt(nowMs: Long): Boolean {
            reserveReviewCalls++
            if (throwOnWrite) error("disk io error")
            if (failWrites || failCandidateReservations) return false
            state = state.copy(lastReviewAttemptMs = nowMs)
            return true
        }

        override suspend fun restoreReviewAttempt(previousMs: Long?): Boolean {
            restoreReviewCalls++
            if (throwOnWrite) error("disk io error")
            if (failWrites) return false
            state = state.copy(lastReviewAttemptMs = previousMs)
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
        assertEquals(InAppPresentation.Announcement(annConcurrent), concurrentCoord.activePresentation.value)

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
        assertEquals(InAppPresentation.Announcement(secondAnn), coordinator.activePresentation.value)

        coordinator.dismissActive()
        coordinator.evaluateAutomatic(::normalHostUi) { reviewsLaunched++; ReviewLaunchResult.Launched }
        assertNull(coordinator.activePresentation.value)
        assertEquals(0, reviewsLaunched)

        coordinator.onNewForegroundSession()
        coordinator.evaluateAutomatic(::normalHostUi) { reviewsLaunched++; ReviewLaunchResult.Launched }
        assertEquals(InAppPresentation.Announcement(firstAnn), coordinator.activePresentation.value)
        coordinator.dismissActive()

        coordinator.onNewForegroundSession()
        coordinator.evaluateAutomatic(::normalHostUi) { reviewsLaunched++; ReviewLaunchResult.Launched }
        assertEquals(InAppPresentation.WhatsNew(versionCode = 5, manual = false), coordinator.activePresentation.value)
        coordinator.dismissActive()

        coordinator.onNewForegroundSession()
        coordinator.evaluateAutomatic(::normalHostUi) { reviewsLaunched++; ReviewLaunchResult.Launched }
        assertNull(coordinator.activePresentation.value)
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
        assertNull(coordinator.activePresentation.value)

        // B) Fallo al reservar WhatsNew (anuncio apagado, metadatos ya inicializados)
        currentCfg = currentCfg.copy(announcement = null)
        coordinator.evaluateAutomatic(::normalHostUi) { launchCalls++; ReviewLaunchResult.Launched }
        assertEquals(1, store.reserveWhatsNewCalls)
        assertNull(coordinator.activePresentation.value)

        // C) Fallo al reservar Review (excepción en write tras inicializar): no llama launchReview ni emite telemetría
        currentCfg = currentCfg.copy(whatsNew = WhatsNewConfig(enabled = false))
        store.throwOnWrite = true
        coordinator.evaluateAutomatic(::normalHostUi) { launchCalls++; ReviewLaunchResult.Launched }
        assertEquals(1, store.reserveReviewCalls)
        assertEquals(0, launchCalls)
        assertTrue(events.isEmpty())

        coordinator.requestManual(ManualInAppRequest.WhatsNew)
        assertEquals(InAppPresentation.WhatsNew(versionCode = 5, manual = true), coordinator.activePresentation.value)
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
        assertEquals(InAppPresentation.Announcement(oldAnn), coordinator.activePresentation.value)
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
        assertNull(coordinator.activePresentation.value)

        // Subir a revision=2 sí vuelve a ser elegible
        val rev2 = oldAnn.copy(revision = 2, endEpochMs = now + 50_000L)
        cfg = InAppMessagingConfig(announcement = rev2)
        coordinator.onNewForegroundSession()
        coordinator.evaluateAutomatic(::normalHostUi) { ReviewLaunchResult.Unavailable }
        assertEquals(InAppPresentation.Announcement(rev2), coordinator.activePresentation.value)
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
        assertNull(coord.activePresentation.value)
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
        val shown = coord2.activePresentation.value!!
        now = t0 + 10_000L // expira antes de confirmar impresión
        coord2.confirmImpression(shown)
        assertNull(coord2.activePresentation.value)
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
        assertNull(coordinator.activePresentation.value)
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

        // Gateway disponible pero launchReview devuelve Unavailable -> NO quema cooldown ni emite REVIEW_ATTEMPTED
        gatewayAvailable = true
        reviewOutcome = ReviewLaunchResult.Unavailable
        coordinator.onNewForegroundSession()
        coordinator.evaluateAutomatic(::normalHostUi) { reviewOutcome }
        assertEquals(1, store.reserveReviewCalls)
        assertEquals(1, store.restoreReviewCalls)
        assertNull(store.state.lastReviewAttemptMs)
        assertFalse(InAppTelemetryEvent.REVIEW_ATTEMPTED in events)

        // Si ya había un intento previo expirado y el nuevo launch devuelve Unavailable, restaura el previo exacto
        val previousExpiredMs = t0 - 130L * MILLIS_PER_DAY
        store.state = store.state.copy(lastReviewAttemptMs = previousExpiredMs)
        coordinator.evaluateAutomatic(::normalHostUi) { ReviewLaunchResult.Unavailable }
        assertEquals(previousExpiredMs, store.state.lastReviewAttemptMs)
        assertFalse(InAppTelemetryEvent.REVIEW_ATTEMPTED in events)

        // Gateway disponible y lanza/quota -> persiste intento y emite REVIEW_ATTEMPTED
        store.state = store.state.copy(lastReviewAttemptMs = null)
        reviewOutcome = ReviewLaunchResult.QuotaSkipped
        coordinator.onNewForegroundSession()
        coordinator.evaluateAutomatic(::normalHostUi) { reviewOutcome }
        assertEquals(t0, store.state.lastReviewAttemptMs)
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
        assertEquals(InAppPresentation.Announcement(ann), coordinator.activePresentation.value)
        coordinator.dismissActive()

        // Ruta != HOME y cupo automático gastado: peticiones manuales funcionan sin restricciones
        coordinator.requestManual(ManualInAppRequest.WhatsNew)
        assertEquals(InAppPresentation.WhatsNew(versionCode = 5, manual = true), coordinator.activePresentation.value)
        coordinator.dismissActive()

        coordinator.requestManual(ManualInAppRequest.RecommendPrompt)
        assertEquals(InAppPresentation.RecommendPrompt, coordinator.activePresentation.value)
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
        val shown = coordinator.activePresentation.value!!
        coordinator.confirmImpression(shown)
        coordinator.confirmImpression(shown) // rotación/cambio de idioma
        assertEquals(1, events.count { it == InAppTelemetryEvent.IN_APP_SHOWN })
    }
}
