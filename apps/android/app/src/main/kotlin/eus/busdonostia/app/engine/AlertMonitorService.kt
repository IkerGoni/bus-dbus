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
import eus.busdonostia.app.domain.resumeAfterStop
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

    @Volatile
    private var lastStartId = 0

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
            observeRuleSnapshots = { container.alerts.drop(1).filterNotNull() },
        )
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        running = true
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val now = System.currentTimeMillis()
        val cfg = container.configRepository.config.value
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
            loop?.cancel()
            loop = null
            running = false
            stopSelf()
            return START_NOT_STICKY
        }
        cancelStopped(this)
        lastStartId = startId
        running = true
        if (loop?.isActive == true) {
            wake.trySend(Unit)
        } else {
            loop = scope.launch { runUntilStopped() }
        }
        return START_NOT_STICKY
    }

    /** Android 15+: `dataSync` tiene 6 h cada 24 h. Con el tope de `maxWatchHours` (3 h por defecto) no debería pasar; si pasa, se avisa. */
    override fun onTimeout(startId: Int, fgsType: Int) {
        loop?.cancel()
        loop = null
        running = false
        try {
            notifyStopped(this, R.string.notif_stopped_time_limit)
        } finally {
            stopSelf()
        }
    }

    override fun onDestroy() {
        running = false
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
                    val stopMin = container.configRepository.config.value.polling.noServiceStopMin
                    notifyStopped(this, R.string.notif_stopped_no_service, stopMin)
                }
                val stopId = lastStartId
                running = false
                val alertsCfg = container.configRepository.config.value.alerts
                val latestRules = savedRules()
                val suppressed = unnotifiedAlerts.prune(
                    currentRules = latestRules,
                    canNotifyAlert = { canNotifyAlert(this, it) },
                    canNotifyWatchExpired = { canNotifyArrivals(this) },
                )
                // Un aviso guardado antes de soltar `running` no arrancó el servicio (lo veía vivo): se relee la BD.
                if (resumeAfterStop(
                        action = action,
                        rules = latestRules,
                        nowMs = System.currentTimeMillis(),
                        canNotify = { canNotifyAlert(this, it.mode) },
                        skipRuleIds = suppressed.keys,
                        alertsConfig = alertsCfg,
                    )
                ) {
                    running = true
                    continue
                }
                // Handoff sincronizado en hilo principal con `onStartCommand`: evita dejar el servicio vivo sin bucle.
                val stopped = withContext(Dispatchers.Main.immediate) {
                    if (lastStartId != stopId) {
                        running = true
                        false
                    } else if (stopSelfResult(stopId)) {
                        loop = null
                        running = false
                        true
                    } else {
                        running = true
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

        /** El servicio está vivo (o arrancando): no hace falta volver a arrancarlo. */
        @Volatile
        var running = false
            private set

        /** Arranca la vigilancia. En Android 12+/15+ puede fallar en segundo plano o por cuota `dataSync`; devuelve false sin tumbar la app. */
        fun start(context: Context): Boolean = try {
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
