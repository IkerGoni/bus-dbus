package eus.busdonostia.app.engine

import android.app.Notification
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.util.Log
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.room.withTransaction
import eus.busdonostia.app.AppContainer
import eus.busdonostia.app.BusDonostiaApp
import eus.busdonostia.app.R
import eus.busdonostia.app.data.db.toDomain
import eus.busdonostia.app.domain.AlertRule
import eus.busdonostia.app.domain.EngineAction
import eus.busdonostia.app.domain.failedTick
import eus.busdonostia.app.domain.monitorableRules
import eus.busdonostia.app.domain.nextPollDelayMs
import eus.busdonostia.app.domain.pollDelayMs
import eus.busdonostia.app.domain.remainingMinutes
import eus.busdonostia.app.domain.resumeAfterStop
import eus.busdonostia.app.data.system.readSystemStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Motor de avisos (04-android-platform.md §1): Foreground Service `dataSync` que,
 * mientras haya avisos en vigilancia con canal disponible, consulta sus paradas (según
 * [nextPollDelayMs] y `PollingConfig` de `config.json`) y dispara lo que esté `TRIGGERED`:
 * consume el aviso atómicamente si no cambió y notifica (un solo uso).
 */
class AlertMonitorService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var loop: Job? = null

    /** Despierta la vuelta antes de tiempo (nuevo arranque o cambio en los avisos). */
    private val wake = Channel<Unit>(Channel.CONFLATED)

    private var lastStartId = 0
    private var stopping = false

    private val container: AppContainer get() = (application as BusDonostiaApp).container

    internal var foregroundStarter: (Notification) -> Unit = { notification ->
        ServiceCompat.startForeground(
            this,
            MONITORING_NOTIFICATION_ID,
            notification,
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
        )
    }

    private val tickRunner: AlertTickRunner by lazy {
        AlertTickRunner(
            readRules = { container.database.alerts().getAll().map { it.toDomain() } },
            consumeIfUnchanged = ::consumeIfUnchanged,
            readFeeds = { container.live.feeds.value },
            fetchStops = { container.live.fetchStops(it) },
            alertsConfig = { container.configRepository.config.value.alerts },
            pollingConfig = { container.configRepository.config.value.polling },
            freshnessConfig = { container.configRepository.config.value.freshness },
            nowMs = System::currentTimeMillis,
            canNotifyAlert = { canNotifyAlert(this, it) },
            canNotifyWatchExpired = { canNotifyArrivals(this) },
            onNotifyArrival = { firing, now, alertsCfg -> notifyArrival(this, firing, now, alertsCfg) },
            onNotifyWatchExpired = { rule, maxHours -> notifyWatchExpired(this, rule, maxHours) },
            onUpdateMonitoring = { watching, intervalSec -> updateMonitoringNotification(this, watching, intervalSec) },
            unnotified = unnotifiedAlerts,
            onAlertFired = { firing, now, alertsCfg ->
                val remaining = remainingMinutes(firing.arrival, now + alertsCfg.triggerBufferSec * 1_000L)
                container.settings.recordAlertFired(
                    alertId = firing.rule.id,
                    minutesAhead = firing.rule.minutesAhead,
                    remainingAtTriggerMinutes = remaining,
                    alertsConfig = alertsCfg,
                    batteryUnrestricted = readSystemStatus(this).batteryUnrestricted,
                )
            },
        )
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val now = System.currentTimeMillis()
        val cfg = container.configRepository.config.value
        val store = container.monitoringStore
        val saved = container.alerts.value
        val suppressed = if (saved != null) {
            unnotifiedAlerts.prune(
                currentRules = saved,
                canNotifyAlert = { canNotifyAlert(this, it) },
                canNotifyWatchExpired = { canNotifyArrivals(this) },
            )
        } else {
            unnotifiedAlerts.snapshot()
        }
        val watching = monitorableRules(
            rules = saved.orEmpty(),
            nowMs = now,
            canNotifyAlert = { canNotifyAlert(this, it) },
            suppressed = suppressed,
            alertsConfig = cfg.alerts,
        )
        if (!promoteToForeground(watching)) {
            val previous = (store.status.value as? MonitoringStatus.Starting)?.previousStop
            stopInterrupted(previous ?: MonitoringStopReason.SERVICE_LOST)
            return START_NOT_STICKY
        }
        cancelStopped(this)
        val keepLoop = !stopping && loop?.isActive == true
        stopping = false
        lastStartId = startId
        if (keepLoop) {
            store.foregroundAlreadyWatching()
            wake.trySend(Unit)
        } else {
            loop = scope.launch {
                try {
                    store.foregroundReady()
                    runUntilStopped()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "Se interrumpió la vigilancia en segundo plano", e)
                    withContext(Dispatchers.Main.immediate) {
                        if (!stopping) stopInterrupted(MonitoringStopReason.SERVICE_LOST)
                    }
                }
            }
        }
        return START_NOT_STICKY
    }

    /** Android 15+: `dataSync` tiene 6 h cada 24 h. Con el tope de `maxWatchHours` (3 h por defecto) no debería pasar; si pasa, se avisa. */
    override fun onTimeout(startId: Int) = stopForTimeLimit()

    override fun onTimeout(startId: Int, fgsType: Int) = stopForTimeLimit()

    private fun stopForTimeLimit() {
        if (stopping) return
        try {
            stopInterrupted(MonitoringStopReason.TIME_LIMIT)
        } finally {
            notifyStopped(this, R.string.notif_stopped_time_limit)
        }
    }

    /** Parada no pedida por el motor: queda registrada para que Mis avisos ofrezca reanudar. */
    private fun stopInterrupted(reason: MonitoringStopReason) {
        stopping = true
        container.monitoringStore.interrupted(reason)
        loop?.cancel()
        loop = null
        stopSelf()
    }

    override fun onDestroy() {
        if (!stopping) container.monitoringStore.interrupted(MonitoringStopReason.SERVICE_LOST)
        loop = null
        scope.cancel()
        super.onDestroy()
    }

    private fun promoteToForeground(watching: List<AlertRule>): Boolean = try {
        foregroundStarter(monitoringNotification(this, watching, pollIntervalSec()))
        true
    } catch (e: IllegalStateException) {
        // Android 12+/15+: ForegroundServiceStartNotAllowedException (incl. cuota dataSync agotada) o arranque en segundo plano.
        Log.w(TAG, "no se pudo pasar el servicio de vigilancia a primer plano", e)
        false
    } catch (e: SecurityException) {
        Log.w(TAG, "restricción de seguridad al pasar el servicio de vigilancia a primer plano", e)
        false
    }

    private fun pollIntervalSec(): Int = container.configRepository.config.value.polling.baseBackgroundSec

    private suspend fun consumeIfUnchanged(
        expected: AlertRule,
        canNotifyNow: () -> Boolean,
        publish: () -> Unit,
    ): ConsumeOutcome = container.database.withTransaction {
        val dao = container.database.alerts()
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
        } catch (e: Exception) {
            Log.w(TAG, "no se pudo publicar la notificación del aviso; se conserva en BD", e)
            false
        }
        if (!published) {
            return@withTransaction ConsumeOutcome.PUBLISH_FAILED
        }
        dao.delete(expected.id)
        ConsumeOutcome.CONSUMED
    }

    private suspend fun runUntilStopped() {
        val ruleChanges = scope.launch { container.alerts.filterNotNull().drop(1).collect { wake.trySend(Unit) } }
        try {
            while (true) {
                val action = watchUntilDone()
                if (action == EngineAction.STOP_NO_SERVICE) {
                    withContext(Dispatchers.Main.immediate) {
                        val stopMin = container.configRepository.config.value.polling.noServiceStopMin
                        stopInterrupted(MonitoringStopReason.NO_SERVICE)
                        notifyStopped(this@AlertMonitorService, R.string.notif_stopped_no_service, stopMin)
                    }
                    return
                }
                // Handoff en hilo principal con `onStartCommand`: un startId que llega durante la
                // relectura de Room (o un aviso guardado justo antes) mantiene el bucle vivo.
                val stopped = withContext(Dispatchers.Main.immediate) {
                    val stopId = lastStartId
                    val store = container.monitoringStore
                    store.checkingForNewRules()
                    val alertsCfg = container.configRepository.config.value.alerts
                    val latestRules = savedRules()
                    val suppressed = unnotifiedAlerts.prune(
                        currentRules = latestRules,
                        canNotifyAlert = { canNotifyAlert(this@AlertMonitorService, it) },
                        canNotifyWatchExpired = { canNotifyArrivals(this@AlertMonitorService) },
                    )
                    val needsMoreWatching = resumeAfterStop(
                        action = action,
                        rules = latestRules,
                        nowMs = System.currentTimeMillis(),
                        canNotify = { canNotifyAlert(this@AlertMonitorService, it.mode) },
                        skipRuleIds = suppressed.keys,
                        alertsConfig = alertsCfg,
                    )
                    if (!needsMoreWatching && lastStartId == stopId && stopSelfResult(stopId)) {
                        stopping = true
                        loop = null
                        store.idle()
                        true
                    } else {
                        store.continueWatching()
                        false
                    }
                }
                if (stopped) return
            }
        } finally {
            ruleChanges.cancel()
        }
    }

    private suspend fun savedRules(): List<AlertRule> = try {
        container.database.alerts().getAll().map { it.toDomain() }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w(TAG, "no se pudieron releer los avisos al parar", e)
        emptyList()
    }

    /** Vueltas cada `baseBackgroundSec` (o el escalón adaptativo) hasta que el motor decide parar. */
    private suspend fun watchUntilDone(): EngineAction {
        var troubleSinceMs: Long? = null
        while (true) {
            wake.tryReceive()
            val pollingCfg = container.configRepository.config.value.polling
            val baseMs = pollingCfg.baseBackgroundSec * 1_000L
            val outcome = try {
                tickRunner.executeTick(baseMs, troubleSinceMs)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Un fallo inesperado (BD, bug) no tumba la vigilancia, pero cuenta como problema:
                // si sigue noServiceStopMin, el motor se para y lo notifica.
                Log.w(TAG, "vuelta del motor fallida", e)
                val failed = failedTick(troubleSinceMs, System.currentTimeMillis(), pollingCfg)
                TickOutcome(
                    troubleSinceMs = failed.troubleSinceMs,
                    action = failed.action,
                    delayMs = pollDelayMs(null, baseMs, pollingCfg),
                )
            }
            troubleSinceMs = outcome.troubleSinceMs
            if (outcome.action != EngineAction.CONTINUE) return outcome.action
            if (!outcome.immediateNextTick) {
                withTimeoutOrNull(outcome.delayMs) { wake.receive() }
            }
        }
    }

    companion object {
        private const val TAG = "AlertMonitorService"

        internal val unnotifiedAlerts = UnnotifiedAlertRegistry()

        /** Arranca la vigilancia. En Android 12+/15+ puede fallar en segundo plano o por cuota `dataSync`; devuelve false sin tumbar la app. */
        internal fun start(context: Context): Boolean = try {
            ContextCompat.startForegroundService(context, Intent(context, AlertMonitorService::class.java))
            true
        } catch (e: IllegalStateException) {
            // ForegroundServiceStartNotAllowedException (12+, cuota dataSync 15+) o arranque en segundo plano (8+).
            Log.w(TAG, "no se pudo iniciar el servicio de vigilancia", e)
            false
        } catch (e: SecurityException) {
            Log.w(TAG, "restricción de seguridad al iniciar el servicio de vigilancia", e)
            false
        }
    }
}
