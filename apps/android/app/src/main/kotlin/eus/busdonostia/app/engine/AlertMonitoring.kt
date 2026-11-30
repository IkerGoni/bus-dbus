package eus.busdonostia.app.engine

import android.content.Context
import eus.busdonostia.app.domain.AlertMode
import eus.busdonostia.app.domain.AlertRule
import eus.busdonostia.app.domain.AlertsConfig
import eus.busdonostia.app.domain.monitorableRules
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Decide si hay que arrancar el servicio: algún aviso en vigilancia con canal disponible y sin
 * estar ya pendiente de notificar. Si Android no deja arrancar desde segundo plano o por cuota
 * `dataSync`, [startService] devuelve `false` sin tumbar la app.
 */
internal fun ensureMonitoring(
    rules: List<AlertRule>,
    nowMs: Long,
    alertsConfig: AlertsConfig = AlertsConfig(),
    isRunning: () -> Boolean,
    canNotifyAlert: (AlertMode) -> Boolean,
    canNotifyWatchExpired: () -> Boolean,
    unnotified: UnnotifiedAlertRegistry,
    startService: () -> Boolean,
): Boolean {
    val suppressed = unnotified.prune(rules, canNotifyAlert, canNotifyWatchExpired)
    if (isRunning()) return true
    if (monitorableRules(rules, nowMs, canNotifyAlert, suppressed, alertsConfig).isEmpty()) return true
    return startService()
}

/**
 * Arranque del motor (H9) desde primer plano: al abrir la app y con cada cambio de avisos
 * (guardar, switch, Deshacer) mientras alguna actividad está visible. [MonitoringStore] decide si
 * ya hay vigilancia en curso y conserva las interrupciones hasta que el usuario reanuda.
 */
class MonitoringStarter(
    private val context: Context,
    private val alerts: StateFlow<List<AlertRule>?>,
    private val store: MonitoringStore,
    scope: CoroutineScope,
    private val alertsConfig: () -> AlertsConfig = { AlertsConfig() },
) {
    private val visible = MutableStateFlow(false)
    private var startedActivities = 0

    init {
        scope.launch(Dispatchers.Main.immediate) {
            val ready = store.status.map { it != MonitoringStatus.Loading }.distinctUntilChanged()
            combine(alerts, visible, ready) { rules, isVisible, isReady ->
                rules.takeIf { isVisible && isReady }
            }.collect { rules ->
                if (rules != null) startIfNeeded(rules, explicit = false)
            }
        }
    }

    fun onActivityStarted() {
        startedActivities++
        visible.value = true
    }

    fun onActivityStopped() {
        startedActivities--
        visible.value = startedActivities > 0
    }

    /** Reanudar explícito desde Mis avisos tras una interrupción. */
    fun resume() {
        alerts.value?.let { startIfNeeded(it, explicit = true) }
    }

    private fun startIfNeeded(rules: List<AlertRule>, explicit: Boolean) {
        if (!visible.value) return
        ensureMonitoring(
            rules = rules,
            nowMs = System.currentTimeMillis(),
            alertsConfig = alertsConfig(),
            isRunning = { false },
            canNotifyAlert = { canNotifyAlert(context, it) },
            canNotifyWatchExpired = { canNotifyArrivals(context) },
            unnotified = AlertMonitorService.unnotifiedAlerts,
            startService = {
                if (!store.beginStart(explicit)) {
                    true
                } else {
                    AlertMonitorService.start(context).also { started -> if (!started) store.startRejected() }
                }
            },
        )
    }
}
