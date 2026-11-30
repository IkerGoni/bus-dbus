package eus.busdonostia.app.engine

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import eus.busdonostia.app.data.live.StopFeeds
import eus.busdonostia.app.data.settings.SettingsStore
import eus.busdonostia.app.domain.AlertRule
import eus.busdonostia.app.domain.AlertsConfig
import eus.busdonostia.app.domain.Arrival
import eus.busdonostia.app.domain.ArrivalSource
import eus.busdonostia.app.domain.FreshnessConfig
import eus.busdonostia.app.domain.PollingConfig
import eus.busdonostia.app.domain.StopFeed
import eus.busdonostia.app.domain.StopFeedStatus
import eus.busdonostia.app.domain.remainingMinutes
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class BatteryBannerSettingsTest {
    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    private fun newStore(scope: CoroutineScope, name: String): SettingsStore =
        SettingsStore({ context.getSharedPreferences(name, Context.MODE_PRIVATE) }, scope)

    @Test
    fun disparoAntesDeLeerPreferenciasRespetaLaMarcaInmediataPersistida() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val releaseRead = CountDownLatch(1)
        val prefs = context.getSharedPreferences("battery_banner_delayed_load", Context.MODE_PRIVATE)
        prefs.edit()
            .putStringSet("expected_immediate_alerts", setOf("immediate"))
            .putBoolean("battery_banner_dismissed", true)
            .commit()
        val store = SettingsStore({
            check(releaseRead.await(10, TimeUnit.SECONDS))
            prefs
        }, scope)
        try {
            val fired = async(start = CoroutineStart.UNDISPATCHED) {
                store.recordAlertFired("immediate", 5, 2, batteryUnrestricted = false)
            }
            releaseRead.countDown()
            assertFalse(withTimeout(10_000) { fired.await() })
            assertTrue(store.batteryBannerDismissed.value)
            assertFalse(store.batteryLateTriggerDetected.value)
        } finally {
            releaseRead.countDown()
            scope.cancel()
        }
    }

    @Test
    fun descarteYReactivacionDelBannerConDisparoRealYExclusionDeInmediatoPrevisto() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val prefsName = "battery_banner_test_1"
            val store = newStore(scope, prefsName)
            store.ready.first { it }
            val cfg = AlertsConfig(batteryLateTriggerMinMinutes = 1)

            assertFalse(store.batteryBannerDismissed.value)
            store.dismissBatteryBanner()
            assertTrue(store.batteryBannerDismissed.value)
            assertFalse(store.batteryLateTriggerDetected.value)

            // 1. Disparo puntual en hora (0 min de retraso): NO reactiva.
            assertFalse(
                store.recordAlertFired(
                    alertId = "on-time",
                    minutesAhead = 5,
                    remainingAtTriggerMinutes = 5,
                    alertsConfig = cfg,
                    batteryUnrestricted = false,
                ),
            )
            assertTrue(store.batteryBannerDismissed.value)

            // 2. Disparo inmediato previsto («Sonará al guardar»): excluido aunque remaining sea 2 < 5.
            store.setExpectedImmediateAlert("immediate-1", expectedImmediate = true)
            assertFalse(
                store.recordAlertFired(
                    alertId = "immediate-1",
                    minutesAhead = 5,
                    remainingAtTriggerMinutes = 2,
                    alertsConfig = cfg,
                    batteryUnrestricted = false,
                ),
            )
            assertTrue(store.batteryBannerDismissed.value)
            assertFalse(store.batteryLateTriggerDetected.value)

            // 3. Disparo real con exactamente 1 min menos (remaining = 4, minutesAhead = 5) con batería restringida -> reactiva!
            assertTrue(
                store.recordAlertFired(
                    alertId = "late-exact",
                    minutesAhead = 5,
                    remainingAtTriggerMinutes = 4,
                    alertsConfig = cfg,
                    batteryUnrestricted = false,
                ),
            )
            assertFalse(store.batteryBannerDismissed.value)
            assertTrue(store.batteryLateTriggerDetected.value)

            // 4. Descartar de nuevo y comprobar que con batería sin restricciones no se reactiva.
            store.dismissBatteryBanner()
            assertTrue(store.batteryBannerDismissed.value)
            assertFalse(
                store.recordAlertFired(
                    alertId = "late-unrestricted",
                    minutesAhead = 5,
                    remainingAtTriggerMinutes = 2,
                    alertsConfig = cfg,
                    batteryUnrestricted = true,
                ),
            )
            assertTrue(store.batteryBannerDismissed.value)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun alertTickRunnerConectaDisparoConsumidoConReactivacionDelBanner() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val store = newStore(scope, "battery_banner_tick_test")
            store.ready.first { it }
            store.dismissBatteryBanner()
            assertTrue(store.batteryBannerDismissed.value)

            val now = 1_700_000_000_000L
            val rule = AlertRule(
                id = "a-late",
                stopId = "1281",
                stopName = "Boulevard 15",
                lineId = "28",
                destination = "Ospitaleak",
                minutesAhead = 5,
                active = true,
                createdAtMs = now - 10 * 60_000L,
            )
            val lateArrival = Arrival("28", "32", "Ospitaleak", 4, null, ArrivalSource.LIVE, now, null)
            val feed = StopFeed(StopFeedStatus.OK, listOf(lateArrival), null, now, "Boulevard 15")
            val feeds = mapOf("1281" to StopFeeds(feed, feed))

            val runner = AlertTickRunner(
                readRules = { listOf(rule) },
                consumeIfUnchanged = { _, _, publish ->
                    publish()
                    ConsumeOutcome.CONSUMED
                },
                readFeeds = { feeds },
                fetchStops = {},
                alertsConfig = { AlertsConfig(batteryLateTriggerMinMinutes = 1) },
                pollingConfig = { PollingConfig() },
                freshnessConfig = { FreshnessConfig() },
                nowMs = { now },
                canNotifyAlert = { true },
                canNotifyWatchExpired = { true },
                onNotifyArrival = { _, _, _ -> },
                onNotifyWatchExpired = { _, _ -> },
                onUpdateMonitoring = { _, _ -> },
                unnotified = UnnotifiedAlertRegistry(),
                onAlertFired = { firing, tickNow, cfg ->
                    val remaining = remainingMinutes(firing.arrival, tickNow + cfg.triggerBufferSec * 1_000L)
                    store.recordAlertFired(
                        alertId = firing.rule.id,
                        minutesAhead = firing.rule.minutesAhead,
                        remainingAtTriggerMinutes = remaining,
                        alertsConfig = cfg,
                        batteryUnrestricted = false,
                    )
                },
            )

            runner.executeTick(baseMs = 30_000L, troubleSinceMs = null)
            assertFalse("Un disparo real con 4 min <= 5 min - 1 debe reactivar el banner", store.batteryBannerDismissed.value)
            assertTrue(store.batteryLateTriggerDetected.value)
        } finally {
            scope.cancel()
        }
    }
}
