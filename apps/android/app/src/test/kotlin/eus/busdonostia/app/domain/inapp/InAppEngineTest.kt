package eus.busdonostia.app.domain.inapp

import eus.busdonostia.app.domain.AnnouncementConfig
import eus.busdonostia.app.domain.InAppActionDestination
import eus.busdonostia.app.domain.InAppMessagingConfig
import eus.busdonostia.app.domain.LocalizedCopyEntry
import eus.busdonostia.app.domain.LocalizedInAppCopy
import eus.busdonostia.app.domain.ReviewPromptConfig
import eus.busdonostia.app.domain.WhatsNewConfig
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
        var failReads: Boolean = false,
        var failWrites: Boolean = false,
        var throwOnWrite: Boolean = false,
    ) : InAppMessageStore {
        var state: InAppPersistedState = initial
        var reserveReviewCalls: Int = 0

        override suspend fun read(): InAppPersistedState? = if (failReads) null else state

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

        override suspend fun reserveAnnouncement(marker: ConsumedAnnouncementMarker, nowMs: Long): Boolean {
            if (throwOnWrite) error("disk io error")
            if (failWrites) return false
            val pruned = pruneExpiredConsumed(state.consumedAnnouncements, nowMs)
            val updated = if (pruned.any { it.id == marker.id && it.revision == marker.revision }) pruned else pruned + marker
            state = state.copy(consumedAnnouncements = updated)
            return true
        }

        override suspend fun reserveWhatsNew(versionCode: Int): Boolean {
            if (throwOnWrite) error("disk io error")
            if (failWrites) return false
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
            if (throwOnWrite) error("disk io error")
            if (failWrites) return false
            reserveReviewCalls++
            state = state.copy(lastReviewAttemptMs = nowMs)
            return true
        }
    }

    @Test
    fun disparadoresSimultaneosRespetanPrioridadYCupoUnoPorSesion() = runTest {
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
        var now = t0
        var reviewsLaunched = 0
        val coordinator = InAppMessageCoordinator(
            store = store,
            installMetadataReader = { InstallMetadataSnapshot(versionCode = 5, firstInstallTimeMs = 100L, lastUpdateTimeMs = 200L) },
            currentVersionCodeProvider = { 5 },
            configProvider = { cfg },
            nowMs = { now },
            isReviewAvailable = { true },
        )

        // Sesión 1: gana el comunicado con desempate determinista por id ("a-notice" < "b-notice").
        coordinator.evaluateAutomatic(::normalHostUi) { reviewsLaunched++; ReviewLaunchResult.Launched }
        assertEquals(InAppPresentation.Announcement(secondAnn), coordinator.activePresentation.value)

        // Aunque se cierre en la misma sesión, el cupo de 1 automático por sesión bloquea b-notice / WhatsNew / Review.
        coordinator.dismissActive()
        coordinator.evaluateAutomatic(::normalHostUi) { reviewsLaunched++; ReviewLaunchResult.Launched }
        assertNull(coordinator.activePresentation.value)
        assertEquals(0, reviewsLaunched)

        // Sesión 2 (background -> foreground): 2º comunicado añadido solo por datos ("b-notice").
        coordinator.onNewForegroundSession()
        coordinator.evaluateAutomatic(::normalHostUi) { reviewsLaunched++; ReviewLaunchResult.Launched }
        assertEquals(InAppPresentation.Announcement(firstAnn), coordinator.activePresentation.value)
        coordinator.dismissActive()

        // Sesión 3: ya no quedan comunicados -> sale Novedades pendiente de la actualización.
        coordinator.onNewForegroundSession()
        coordinator.evaluateAutomatic(::normalHostUi) { reviewsLaunched++; ReviewLaunchResult.Launched }
        assertEquals(InAppPresentation.WhatsNew(versionCode = 5, manual = false), coordinator.activePresentation.value)
        coordinator.dismissActive()

        // Sesión 4: ya no quedan comunicados ni novedades -> lanza Review.
        coordinator.onNewForegroundSession()
        coordinator.evaluateAutomatic(::normalHostUi) { reviewsLaunched++; ReviewLaunchResult.Launched }
        assertNull(coordinator.activePresentation.value)
        assertEquals(1, reviewsLaunched)
    }

    @Test
    fun falloDePersistenciaSuprimeAutomaticoSinRomperLaApp() = runTest {
        val failingStore = FakeInAppMessageStore(
            initial = InAppPersistedState(lastSeenVersionCode = 4),
            failWrites = true,
        )
        val cfg = InAppMessagingConfig(
            whatsNew = WhatsNewConfig(enabled = true),
            announcement = announcement("a1"),
        )
        val coordinator = InAppMessageCoordinator(
            store = failingStore,
            installMetadataReader = { InstallMetadataSnapshot(5, 100L, 200L) },
            currentVersionCodeProvider = { 5 },
            configProvider = { cfg },
            nowMs = { t0 },
            isReviewAvailable = { false },
        )

        coordinator.evaluateAutomatic(::normalHostUi) { ReviewLaunchResult.Unavailable }
        assertNull(coordinator.activePresentation.value)

        // Incluso lanzando excepción al persistir, la app sigue operativa (manuales desde Ajustes funcionan).
        failingStore.throwOnWrite = true
        coordinator.evaluateAutomatic(::normalHostUi) { ReviewLaunchResult.Unavailable }
        assertNull(coordinator.activePresentation.value)
        coordinator.requestManual(ManualInAppRequest.WhatsNew)
        assertEquals(InAppPresentation.WhatsNew(versionCode = 5, manual = true), coordinator.activePresentation.value)
    }

    @Test
    fun podaNuncaEliminaComunicadosVigentesYSoloPodaCaducados() = runTest {
        val activeMarker = ConsumedAnnouncementMarker(id = "vigente", revision = 1, endEpochMs = t0 + 50_000L)
        val expiredMarker = ConsumedAnnouncementMarker(id = "caducado", revision = 1, endEpochMs = t0)
        val store = FakeInAppMessageStore(
            initial = InAppPersistedState(
                lastSeenVersionCode = 5,
                lastWhatsNewVersionCode = 5,
                consumedAnnouncements = listOf(activeMarker, expiredMarker),
            ),
        )
        val newAnn = announcement("nuevo", startMs = t0 - 1_000L, endMs = t0 + 20_000L)
        assertTrue(store.reserveAnnouncement(ConsumedAnnouncementMarker(newAnn.id, newAnn.revision, newAnn.endEpochMs), t0))

        assertTrue(activeMarker in store.state.consumedAnnouncements)
        assertFalse(expiredMarker in store.state.consumedAnnouncements)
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
            override suspend fun reserveAnnouncement(marker: ConsumedAnnouncementMarker, nowMs: Long): Boolean {
                val ok = store.reserveAnnouncement(marker, nowMs)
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

        // Gateway disponible -> reserva y lanza review; cuota omitida o error no rompen la app
        gatewayAvailable = true
        reviewOutcome = ReviewLaunchResult.QuotaSkipped
        coordinator.onNewForegroundSession()
        coordinator.evaluateAutomatic(::normalHostUi) { reviewOutcome }
        assertEquals(1, store.reserveReviewCalls)
        assertEquals(t0, store.state.lastReviewAttemptMs)
        assertEquals(1, events.count { it == InAppTelemetryEvent.REVIEW_ATTEMPTED })

        // Antes de 120 días -> bloqueado por cooldown
        now = t0 + 119L * MILLIS_PER_DAY
        coordinator.onNewForegroundSession()
        coordinator.evaluateAutomatic(::normalHostUi) { ReviewLaunchResult.Launched }
        assertEquals(1, store.reserveReviewCalls)

        // A los 120 días exactos -> vuelve a ser elegible (y captura excepción/error del gateway)
        now = t0 + 120L * MILLIS_PER_DAY
        coordinator.onNewForegroundSession()
        coordinator.evaluateAutomatic(::normalHostUi) { error("play review crash") }
        assertEquals(2, store.reserveReviewCalls)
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
