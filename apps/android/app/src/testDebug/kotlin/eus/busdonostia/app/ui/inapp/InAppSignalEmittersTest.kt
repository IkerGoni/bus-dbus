package eus.busdonostia.app.ui.inapp

import android.app.Application
import android.os.Looper
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import eus.busdonostia.app.AppContainer
import eus.busdonostia.app.TestData
import eus.busdonostia.app.data.db.toEntity
import eus.busdonostia.app.data.diagnostics.QaMilestone
import eus.busdonostia.app.domain.AlertRule
import eus.busdonostia.app.domain.Arrival
import eus.busdonostia.app.domain.ArrivalSource
import eus.busdonostia.app.domain.FavoriteType
import eus.busdonostia.app.domain.favoriteId
import eus.busdonostia.app.domain.inapp.ConsumedAnnouncementMarker
import eus.busdonostia.app.domain.inapp.InAppMessageStore
import eus.busdonostia.app.domain.inapp.InAppPersistedState
import eus.busdonostia.app.domain.inapp.InAppTelemetryEvent
import eus.busdonostia.app.domain.inapp.InstallMetadataReader
import eus.busdonostia.app.domain.inapp.InstallMetadataSnapshot
import eus.busdonostia.app.ui.alerts.AlertArrivalTarget
import eus.busdonostia.app.ui.alerts.AlertEditViewModel
import eus.busdonostia.app.ui.alerts.AlertEditorRequest
import eus.busdonostia.app.ui.alerts.AlertEditUiState
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode
import java.util.Collections

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
@LooperMode(LooperMode.Mode.PAUSED)
class InAppSignalEmittersTest {
    private val now = 1_760_000_000_000L

    private class MemoryStore : InAppMessageStore {
        private var state = InAppPersistedState()
        override suspend fun read(): InAppPersistedState = state
        override suspend fun recordInstallMetadata(
            lastSeenVersionCode: Int,
            lastWhatsNewVersionCode: Int?,
            pendingWhatsNewVersionCode: Int?,
        ): Boolean {
            state = state.copy(
                lastSeenVersionCode = lastSeenVersionCode,
                lastWhatsNewVersionCode = lastWhatsNewVersionCode,
                pendingWhatsNewVersionCode = pendingWhatsNewVersionCode,
            )
            return true
        }

        override suspend fun reserveAnnouncement(marker: ConsumedAnnouncementMarker): Boolean = true
        override suspend fun reserveWhatsNew(versionCode: Int): Boolean = true
        override suspend fun recordArrivalDay(localDateKey: String): Boolean {
            state = state.copy(activeArrivalDayKeys = state.activeArrivalDayKeys + localDateKey)
            return true
        }

        override suspend fun reserveReviewAttempt(attemptEpochMs: Long): Boolean = true
        override suspend fun commitReviewAttempt(attemptEpochMs: Long): Boolean = true
        override suspend fun clearPendingReviewAttempt(): Boolean = true
    }

    private fun staticHttp(json: String): OkHttpClient = OkHttpClient.Builder().addInterceptor { chain ->
        Response.Builder()
            .request(chain.request())
            .protocol(Protocol.HTTP_1_1)
            .code(200)
            .message("OK")
            .body(json.toResponseBody())
            .build()
    }.build()

    @Test
    fun recordVisibleArrivalsDeduplicaRespuestasCacheadasYToggleFavoriteSoloEmiteEnInsercionReal() = runBlocking {
        val events = Collections.synchronizedList(mutableListOf<InAppTelemetryEvent>())
        val app = ApplicationProvider.getApplicationContext<Application>()
        val container = AppContainer(
            app = app,
            httpClient = staticHttp(TestData.fixture("tiemposParada-1.json")),
            nowMs = { now },
            inAppStore = MemoryStore(),
            installMetadataReader = InstallMetadataReader { InstallMetadataSnapshot(5, now, now) },
            onInAppTelemetry = events::add,
        )
        try {
            withTimeout(10_000) {
                container.settings.ready.first { it }
                container.catalog.first { it != null }
                container.database.favorites().delete(favoriteId(FavoriteType.STOP, "1", null))

                // Llegadas cacheadas (mismo fetchedAtMs) no duplican la señal ARRIVALS_LOADED
                container.recordVisibleArrivals(100_000L)
                container.recordVisibleArrivals(100_000L)
                container.recordVisibleArrivals(100_500L)

                while (events.count { it == InAppTelemetryEvent.ARRIVALS_LOADED } < 2) {
                    shadowOf(Looper.getMainLooper()).idle()
                    delay(10)
                }
                delay(50)
                assertEquals(2, events.count { it == InAppTelemetryEvent.ARRIVALS_LOADED })
                assertEquals(2, container.qaDiagnostics.snapshot()[QaMilestone.ARRIVALS_LOADED])

                // Inserción real -> true y emite FAVORITE_SAVED; borrado -> false y NO emite FAVORITE_SAVED
                assertTrue(container.toggleFavorite(FavoriteType.STOP, "1", null, now))
                assertFalse(container.toggleFavorite(FavoriteType.STOP, "1", null, now + 10))
                assertEquals(1, events.count { it == InAppTelemetryEvent.FAVORITE_SAVED })
                assertEquals(1, container.qaDiagnostics.snapshot()[QaMilestone.FAVORITE_SAVED])
            }
        } finally {
            cancelContainerScope(container)
            container.database.close()
        }
    }

    @Test
    fun alertEditViewModelSoloEmiteAlertSavedTrasCommitRealYNoEnConflicto() = runBlocking {
        val events = Collections.synchronizedList(mutableListOf<InAppTelemetryEvent>())
        val app = ApplicationProvider.getApplicationContext<Application>()
        val container = AppContainer(
            app = app,
            httpClient = staticHttp(TestData.fixture("tiemposParada-1.json")),
            nowMs = { now },
            inAppStore = MemoryStore(),
            installMetadataReader = InstallMetadataReader { InstallMetadataSnapshot(5, now, now) },
            onInAppTelemetry = events::add,
        )
        try {
            withTimeout(10_000) {
                container.settings.ready.first { it }
                container.catalog.first { it != null }
                val existing = AlertRule(
                    id = "existing-signal-28",
                    stopId = "1",
                    stopName = "Boulevard 9",
                    lineId = "28",
                    destination = "Boulevard",
                    minutesAhead = 5,
                    active = true,
                    createdAtMs = now - 60_000L,
                )
                container.database.alerts().insert(existing.toEntity())
                container.live.fetchStop("1")

                val targetArrival = Arrival("28", "32", "Ospitaleak", 36, "07:30", ArrivalSource.SCHEDULED, now, null)
                val vm = AlertEditViewModel(
                    container,
                    AlertEditorRequest.New("1", "28", "Ospitaleak", AlertArrivalTarget(targetArrival, 36)),
                )
                try {
                    awaitState(vm) { !it.loading }
                    vm.setMinutes(10)
                    vm.save(confirmed = false)
                    awaitState(vm) { it.conflict != null }
                    assertEquals(0, events.count { it == InAppTelemetryEvent.ALERT_SAVED })

                    vm.save(confirmed = true)
                    awaitState(vm) { it.saved }
                    assertEquals(1, events.count { it == InAppTelemetryEvent.ALERT_SAVED })
                    assertEquals(1, container.qaDiagnostics.snapshot()[QaMilestone.ALERT_SAVED])
                } finally {
                    vm.viewModelScope.cancel()
                    while (!vm.viewModelScope.coroutineContext.job.isCompleted) {
                        shadowOf(Looper.getMainLooper()).idle()
                        yield()
                    }
                }
            }
        } finally {
            cancelContainerScope(container)
            container.database.close()
        }
    }

    private suspend fun cancelContainerScope(container: AppContainer) {
        container.appScope.cancel()
        while (!container.appScope.coroutineContext.job.isCompleted) {
            shadowOf(Looper.getMainLooper()).idle()
            yield()
        }
    }

    private suspend fun awaitState(
        vm: AlertEditViewModel,
        predicate: (AlertEditUiState) -> Boolean,
    ): AlertEditUiState {
        var latest = vm.state.value
        val collector = vm.viewModelScope.launch { vm.state.collect { latest = it } }
        try {
            while (!predicate(latest)) {
                shadowOf(Looper.getMainLooper()).idle()
                delay(10)
            }
            return latest
        } finally {
            collector.cancel()
            shadowOf(Looper.getMainLooper()).idle()
        }
    }
}
