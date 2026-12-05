package eus.busdonostia.app.data.inapp

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.pm.PackageInfo
import androidx.test.core.app.ApplicationProvider
import eus.busdonostia.app.domain.ReviewPromptConfig
import eus.busdonostia.app.domain.WhatsNewConfig
import eus.busdonostia.app.domain.inapp.ConsumedAnnouncementMarker
import eus.busdonostia.app.domain.inapp.InAppMessagingConfigFixture
import eus.busdonostia.app.domain.inapp.InAppMessageCoordinator
import eus.busdonostia.app.domain.inapp.InAppPresentation
import eus.busdonostia.app.domain.inapp.InAppTelemetryEvent
import eus.busdonostia.app.domain.inapp.InAppUserSignal
import eus.busdonostia.app.domain.inapp.InstallMetadataSnapshot
import eus.busdonostia.app.domain.inapp.InstallOrigin
import eus.busdonostia.app.domain.inapp.ReviewLaunchResult
import eus.busdonostia.app.domain.inapp.HostUiContext
import eus.busdonostia.app.domain.inapp.resolveInstallOrigin
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class InAppDataAdaptersTest {
    @Test
    fun reservaDurableSobreviveANuevaInstanciaDeStoreYCoordinador() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefsName = "inapp_durable_test_${System.nanoTime()}"
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        val cfg = InAppMessagingConfigFixture.singleAnnouncement(id = "camp-1", endEpochMs = 2_000_000_000_000L)
        val hostUi = HostUiContext(
            route = HostUiContext.HOME_ROUTE,
            onboardingCompleted = true,
            isWindowFocused = true,
            isActivityResumed = true,
            permissionDialogActive = false,
            alertEditorOpen = false,
            homeSearchActive = false,
            modalSheetOpen = false,
            pendingExternalEntry = false,
        )

        val store1 = SharedPreferencesInAppMessageStore(
            prefsProvider = { context.getSharedPreferences(prefsName, Context.MODE_PRIVATE) },
            ioDispatcher = dispatcher,
        )
        val coord1 = InAppMessageCoordinator(
            store = store1,
            installMetadataReader = { eus.busdonostia.app.domain.inapp.InstallMetadataSnapshot(5, 100L, 100L) },
            currentVersionCodeProvider = { 5 },
            configProvider = { cfg },
            nowMs = { 1_760_000_000_000L },
            isReviewAvailable = { false },
        )
        coord1.evaluateAutomatic({ hostUi }) { ReviewLaunchResult.Unavailable }
        assertTrue(coord1.activeShowing.value?.presentation is InAppPresentation.Announcement)

        // Simula muerte de proceso: nuevo store y nuevo coordinador sobre el mismo disco.
        val store2 = SharedPreferencesInAppMessageStore(
            prefsProvider = { context.getSharedPreferences(prefsName, Context.MODE_PRIVATE) },
            ioDispatcher = dispatcher,
        )
        val coord2 = InAppMessageCoordinator(
            store = store2,
            installMetadataReader = { eus.busdonostia.app.domain.inapp.InstallMetadataSnapshot(5, 100L, 100L) },
            currentVersionCodeProvider = { 5 },
            configProvider = { cfg },
            nowMs = { 1_760_000_010_000L },
            isReviewAvailable = { false },
        )
        coord2.evaluateAutomatic({ hostUi }) { ReviewLaunchResult.Unavailable }
        assertNull(coord2.activeShowing.value)
        assertEquals(
            listOf(ConsumedAnnouncementMarker("camp-1", 1, 2_000_000_000_000L)),
            store2.read()!!.consumedAnnouncements,
        )
    }

    @Test
    fun marcadorConsumidoEnDiscoNuncaSePodaAlReservarOtroYBloqueaSiSeExtiendeLaVentana() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefsName = "inapp_nopune_test_${System.nanoTime()}"
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        val initialEnd = 1_760_010_000_000L
        var currentCfg = InAppMessagingConfigFixture.singleAnnouncement(id = "camp-reopen", revision = 1, endEpochMs = initialEnd)
        var now = 1_760_000_000_000L
        val hostUi = HostUiContext(
            route = HostUiContext.HOME_ROUTE,
            onboardingCompleted = true,
            isWindowFocused = true,
            isActivityResumed = true,
            permissionDialogActive = false,
            alertEditorOpen = false,
            homeSearchActive = false,
            modalSheetOpen = false,
            pendingExternalEntry = false,
        )

        val store = SharedPreferencesInAppMessageStore(
            prefsProvider = { context.getSharedPreferences(prefsName, Context.MODE_PRIVATE) },
            ioDispatcher = dispatcher,
        )
        val coord = InAppMessageCoordinator(
            store = store,
            installMetadataReader = { eus.busdonostia.app.domain.inapp.InstallMetadataSnapshot(5, 100L, 100L) },
            currentVersionCodeProvider = { 5 },
            configProvider = { currentCfg },
            nowMs = { now },
            isReviewAvailable = { false },
        )

        // 1. Consuma camp-reopen rev=1
        coord.evaluateAutomatic({ hostUi }) { ReviewLaunchResult.Unavailable }
        assertTrue(coord.activeShowing.value?.presentation is InAppPresentation.Announcement)
        coord.dismissActive()

        // 2. Supera su endEpochMs original y reserva otra campaña distinta (antes habría podado camp-reopen)
        now = initialEnd + 50_000L
        currentCfg = InAppMessagingConfigFixture.singleAnnouncement(id = "camp-other", revision = 1, endEpochMs = now + 100_000L)
        coord.onNewForegroundSession()
        coord.evaluateAutomatic({ hostUi }) { ReviewLaunchResult.Unavailable }
        assertTrue(coord.activeShowing.value?.presentation is InAppPresentation.Announcement)
        coord.dismissActive()

        // 3. Config remota extiende la ventana de camp-reopen rev=1: reabriendo app desde disco sigue bloqueada
        currentCfg = InAppMessagingConfigFixture.singleAnnouncement(id = "camp-reopen", revision = 1, endEpochMs = now + 500_000L)
        val reloadedStore = SharedPreferencesInAppMessageStore(
            prefsProvider = { context.getSharedPreferences(prefsName, Context.MODE_PRIVATE) },
            ioDispatcher = dispatcher,
        )
        val reloadedCoord = InAppMessageCoordinator(
            store = reloadedStore,
            installMetadataReader = { eus.busdonostia.app.domain.inapp.InstallMetadataSnapshot(5, 100L, 100L) },
            currentVersionCodeProvider = { 5 },
            configProvider = { currentCfg },
            nowMs = { now },
            isReviewAvailable = { false },
        )
        reloadedCoord.evaluateAutomatic({ hostUi }) { ReviewLaunchResult.Unavailable }
        assertNull(reloadedCoord.activeShowing.value)
    }

    @Test
    fun donostiaCalendarAgrupaPorDiaDeMadridInclusoEnMedianocheYCambioDeDia() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = context.getSharedPreferences("inapp_days_${System.nanoTime()}", Context.MODE_PRIVATE)
        val store = SharedPreferencesInAppMessageStore({ prefs }, UnconfinedTestDispatcher(testScheduler))
        // 2026-12-04 23:55 Europe/Madrid (= 22:55 UTC) y 2026-12-05 00:05 Europe/Madrid (= 23:05 UTC)
        val day1Key = DonostiaCalendar.localDateKey(1_796_424_900_000L) // 2026-12-04T22:55Z -> 23:55 CET
        val day1AgainKey = DonostiaCalendar.localDateKey(1_796_425_020_000L) // 2026-12-04T22:57Z -> 23:57 CET
        val day2Key = DonostiaCalendar.localDateKey(1_796_425_500_000L) // 2026-12-04T23:05Z -> 2026-12-05 00:05 CET
        assertEquals("2026-12-04", day1Key)
        assertEquals("2026-12-04", day1AgainKey)
        assertEquals("2026-12-05", day2Key)

        val coord = InAppMessageCoordinator(
            store = store,
            installMetadataReader = { eus.busdonostia.app.domain.inapp.InstallMetadataSnapshot(5, 100L, 100L) },
            currentVersionCodeProvider = { 5 },
            configProvider = { eus.busdonostia.app.domain.InAppMessagingConfig() },
            nowMs = { 1_796_425_500_000L },
            isReviewAvailable = { false },
        )
        coord.onSignal(InAppUserSignal.ArrivalsVisible(day1Key))
        coord.onSignal(InAppUserSignal.ArrivalsVisible(day1AgainKey))
        coord.onSignal(InAppUserSignal.ArrivalsVisible(day2Key))
        assertEquals(setOf("2026-12-04", "2026-12-05"), store.read()!!.activeArrivalDayKeys)
    }

    @Test
    fun foregroundSessionTrackerMantieneSesionEnRotacionYLaIncrementaAlVolverDeBackground() {
        var newSessions = 0
        val tracker = ForegroundSessionTracker(onNewSession = { newSessions++ })

        val controller = Robolectric.buildActivity(Activity::class.java).setup()
        val activity = controller.get()
        tracker.onActivityStarted(activity)
        assertEquals(1L, tracker.sessionId.value)
        assertEquals(0, newSessions)

        // Rotación / cambio de tema o idioma (isChangingConfigurations == true) -> conserva sesión
        controller.recreate()
        val changingOld = object : Activity() {
            override fun isChangingConfigurations(): Boolean = true
        }
        tracker.onActivityStopped(changingOld)
        tracker.onActivityStarted(controller.get())
        assertEquals(1L, tracker.sessionId.value)
        assertEquals(0, newSessions)

        // Background real (isChangingConfigurations == false) + vuelta a primer plano -> nueva sesión
        tracker.onActivityStopped(controller.get())
        tracker.onActivityStopped(activity)
        assertEquals(1L, tracker.sessionId.value)

        tracker.onActivityStarted(controller.get())
        assertEquals(2L, tracker.sessionId.value)
        assertEquals(1, newSessions)
    }

    @Test
    fun androidAppInstallMetadataProviderDistingueLimpiaVsActualizacionV13() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val pm = shadowOf(context.packageManager)
        @Suppress("DEPRECATION")
        val info = PackageInfo().apply {
            packageName = context.packageName
            versionCode = 5
            longVersionCode = 5L
            firstInstallTime = 1_000_000L
            lastUpdateTime = 2_000_000L
        }
        pm.installPackage(info)

        val provider = AndroidAppInstallMetadataProvider(context, UnconfinedTestDispatcher(testScheduler))
        val snapshot = provider.read()
        assertEquals(5, snapshot.versionCode)
        assertEquals(1_000_000L, snapshot.firstInstallTimeMs)
        assertEquals(2_000_000L, snapshot.lastUpdateTimeMs)
        assertEquals(
            InstallOrigin.UPGRADE,
            resolveInstallOrigin(snapshot.versionCode, null, snapshot.firstInstallTimeMs, snapshot.lastUpdateTimeMs),
        )
    }

    @Test
    fun unavailableReviewGatewaySiempreDevuelveNoDisponible() = runTest {
        val gateway = UnavailableInAppReviewGateway()
        assertFalse(gateway.isAvailable())
        val activity = Robolectric.buildActivity(Activity::class.java).get()
        assertEquals(ReviewLaunchResult.Unavailable, gateway.requestAndLaunch(activity))
    }

    @Test
    fun reservaPendienteDeReviewEnDiscoSeLimpiaAlReiniciarYCommitAtomicoPersisteCooldown() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefsName = "inapp_review_two_phase_${System.nanoTime()}"
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        val now = 1_760_000_000_000L
        val hostUi = HostUiContext(
            route = HostUiContext.HOME_ROUTE,
            onboardingCompleted = true,
            isWindowFocused = true,
            isActivityResumed = true,
            permissionDialogActive = false,
            alertEditorOpen = false,
            homeSearchActive = false,
            modalSheetOpen = false,
            pendingExternalEntry = false,
        )
        val cfg = eus.busdonostia.app.domain.InAppMessagingConfig(
            whatsNew = WhatsNewConfig(enabled = false),
            review = ReviewPromptConfig(enabled = true, minDistinctDays = 3, cooldownDays = 120),
        )

        val store1 = SharedPreferencesInAppMessageStore(
            prefsProvider = { context.getSharedPreferences(prefsName, Context.MODE_PRIVATE) },
            ioDispatcher = dispatcher,
        )
        assertTrue(store1.recordInstallMetadata(5, 5, null))
        assertTrue(store1.recordArrivalDay("2026-12-01"))
        assertTrue(store1.recordArrivalDay("2026-12-02"))
        assertTrue(store1.recordArrivalDay("2026-12-03"))

        // Simula caída/cancelación dejando pendingReviewAttemptMs en disco pero lastReviewAttemptMs == null
        assertTrue(store1.reserveReviewAttempt(now))
        val afterReserve = store1.read()!!
        assertNull(afterReserve.lastReviewAttemptMs)
        assertEquals(now, afterReserve.pendingReviewAttemptMs)

        // Al reiniciar en una instancia fresca, limpia el pendiente y sigue siendo elegible
        val store2 = SharedPreferencesInAppMessageStore(
            prefsProvider = { context.getSharedPreferences(prefsName, Context.MODE_PRIVATE) },
            ioDispatcher = dispatcher,
        )
        val events = mutableListOf<InAppTelemetryEvent>()
        val restartedCoord = InAppMessageCoordinator(
            store = store2,
            installMetadataReader = { InstallMetadataSnapshot(5, 100L, 100L) },
            currentVersionCodeProvider = { 5 },
            configProvider = { cfg },
            nowMs = { now + 5_000L },
            isReviewAvailable = { true },
            onEvent = events::add,
        )
        var launchedCount = 0
        restartedCoord.evaluateAutomatic({ hostUi }) {
            launchedCount++
            ReviewLaunchResult.Launched
        }
        assertEquals(1, launchedCount)
        val afterCommit = store2.read()!!
        assertEquals(now + 5_000L, afterCommit.lastReviewAttemptMs)
        assertNull(afterCommit.pendingReviewAttemptMs)
        assertEquals(listOf(InAppTelemetryEvent.REVIEW_ATTEMPTED), events)
    }
}
