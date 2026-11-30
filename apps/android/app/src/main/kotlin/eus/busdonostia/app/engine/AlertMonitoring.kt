package eus.busdonostia.app.engine

import android.content.Context
import eus.busdonostia.app.domain.AlertRule
import eus.busdonostia.app.domain.AlertsConfig
import eus.busdonostia.app.domain.isWatching
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** Arranque desde primer plano al abrir la app o al guardar/activar un aviso. */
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

    fun resume() {
        alerts.value?.let { startIfNeeded(it, explicit = true) }
    }

    private fun startIfNeeded(rules: List<AlertRule>, explicit: Boolean) {
        if (!visible.value) return
        val now = System.currentTimeMillis()
        val config = alertsConfig()
        if (rules.none { isWatching(it, now, config) }) return
        if (store.beginStart(explicit) && !AlertMonitorService.start(context)) store.startRejected()
    }
}
