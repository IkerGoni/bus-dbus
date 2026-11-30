package eus.busdonostia.app.engine

import android.content.Context
import eus.busdonostia.app.domain.AlertMode
import eus.busdonostia.app.domain.AlertRule
import eus.busdonostia.app.domain.AlertsConfig
import eus.busdonostia.app.domain.monitorableRules
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch

/**
 * Arranca el servicio si algún aviso está en vigilancia con canal disponible y no está ya vivo.
 * Se llama en cada cambio de avisos (guardar, switch, Deshacer) y al abrir la app; si Android no
 * deja arrancar desde segundo plano o por cuota `dataSync`, devuelve `false` sin tumbar la app.
 */
fun ensureMonitoring(
    context: Context,
    rules: List<AlertRule>,
    nowMs: Long,
    alertsConfig: AlertsConfig = AlertsConfig(),
): Boolean = ensureMonitoring(
    rules = rules,
    nowMs = nowMs,
    alertsConfig = alertsConfig,
    isRunning = { AlertMonitorService.running },
    canNotifyAlert = { canNotifyAlert(context, it) },
    canNotifyWatchExpired = { canNotifyArrivals(context) },
    unnotified = AlertMonitorService.unnotifiedAlerts,
    startService = { AlertMonitorService.start(context) },
)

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
 * Arranque del motor (H9): con cada cambio de avisos (guardar, switch, Deshacer) y al
 * abrir la app ([onAppOpened]); si algo queda en vigilancia, arranca el servicio.
 */
class MonitoringStarter(
    private val context: Context,
    private val alerts: StateFlow<List<AlertRule>?>,
    scope: CoroutineScope,
    private val alertsConfig: () -> AlertsConfig = { AlertsConfig() },
) {
    init {
        scope.launch {
            alerts.filterNotNull().collect { rules ->
                ensureMonitoring(context, rules, System.currentTimeMillis(), alertsConfig())
            }
        }
    }

    /** Al abrir la app (tras reiniciar el móvil es la única forma de retomar un aviso). */
    fun onAppOpened() {
        alerts.value?.let { ensureMonitoring(context, it, System.currentTimeMillis(), alertsConfig()) }
    }
}
