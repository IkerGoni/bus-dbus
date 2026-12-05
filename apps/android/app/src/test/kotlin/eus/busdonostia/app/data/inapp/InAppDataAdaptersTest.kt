package eus.busdonostia.app.data.inapp

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.pm.PackageInfo
import androidx.test.core.app.ApplicationProvider
import eus.busdonostia.app.domain.inapp.ConsumedAnnouncementMarker
import eus.busdonostia.app.domain.inapp.InAppMessagingConfigFixture
import eus.busdonostia.app.domain.inapp.InAppMessageCoordinator
import eus.busdonostia.app.domain.inapp.InAppPresentation
import eus.busdonostia.app.domain.inapp.InAppUserSignal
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
        assertTrue(coord1.activePresentation.value is InAppPresentation.Announcement)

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
        assertNull(coord2.activePresentation.value)
        assertEquals(
            listOf(ConsumedAnnouncementMarker("camp-1", 1, 2_000_000_000_000L)),
            store2.read()!!.consumedAnnouncements,
        )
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
}
