package eus.busdonostia.app.ui.alerts

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.room.withTransaction
import eus.busdonostia.app.AppContainer
import eus.busdonostia.app.data.db.toDomain
import eus.busdonostia.app.data.db.toEntity
import eus.busdonostia.app.data.live.feedView
import eus.busdonostia.app.domain.AlertItem
import eus.busdonostia.app.domain.AlertMode
import eus.busdonostia.app.domain.AlertsConfig
import eus.busdonostia.app.domain.AlertRule
import eus.busdonostia.app.domain.ArrivalsView
import eus.busdonostia.app.domain.groupAlerts
import eus.busdonostia.app.domain.withActive
import eus.busdonostia.app.engine.MonitoringStatus
import eus.busdonostia.app.engine.MonitoringStopReason
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class AlertsUiState(
    /** Room aún no ha respondido. */
    val loading: Boolean = true,
    /** ACTIVOS: `TRIGGERED`, `ACTIVE`, en el orden de §3. */
    val active: List<AlertItem> = emptyList(),
    /** PAUSADOS: `INACTIVE` (pausados o caducados). */
    val silenced: List<AlertItem> = emptyList(),
    /** Vista de 5 estados de cada parada vigilada (sin servicio, error, datos viejos). */
    val stopViews: Map<String, ArrivalsView> = emptyMap(),
    val refreshing: Boolean = false,
    val monitoring: MonitoringStatus = MonitoringStatus.Loading,
    val advanceRange: IntRange = AlertsConfig().let { it.minMinutesAhead..it.maxMinutesAhead },
) {
    val isEmpty: Boolean get() = !loading && active.isEmpty() && silenced.isEmpty()

    val monitoringStopReason: MonitoringStopReason? get() = when (monitoring) {
        is MonitoringStatus.Interrupted -> monitoring.reason
        is MonitoringStatus.Starting -> monitoring.previousStop
        else -> null
    }

    /** Alguna parada vigilada sin datos utilizables: banner con `Reintentar`. */
    val anyError: Boolean get() = active.any { stopViews[it.rule.stopId] == ArrivalsView.Error }
}

/** A04 · Mis avisos. */
class AlertsViewModel(private val container: AppContainer) : ViewModel() {
    private val refreshing = MutableStateFlow(false)
    private val writes = Mutex()
    private val liveAndConfig = combine(
        container.live.feeds,
        container.ticker.now,
        container.configRepository.config,
    ) { feeds, nowMs, cfg -> Triple(feeds, nowMs, cfg) }

    val state: StateFlow<AlertsUiState> = combine(
        container.alerts,
        liveAndConfig,
        refreshing,
        container.monitoringStore.status,
    ) { rules, (feeds, nowMs, cfg), isRefreshing, monitoring ->
        if (rules == null) return@combine AlertsUiState()
        val (active, silenced) = groupAlerts(alertItems(rules, feeds, nowMs, cfg.freshness, cfg.alerts))
        AlertsUiState(
            loading = false,
            active = active,
            silenced = silenced,
            stopViews = stopsToWatch(rules).associateWith { feedView(feeds, it, nowMs, cfg.freshness) },
            refreshing = isRefreshing,
            monitoring = monitoring,
            advanceRange = cfg.alerts.minMinutesAhead..cfg.alerts.maxMinutesAhead,
        )
    }.distinctUntilChanged().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), AlertsUiState())

    /** Sondeo de las paradas con avisos activos mientras la pantalla está visible. */
    suspend fun pollWhileVisible() = container.pollStops(container.alerts.filterNotNull().map(::stopsToWatch))

    fun resumeMonitoring() = container.monitoring.resume()

    fun refresh() {
        val rules = container.alerts.value ?: return
        viewModelScope.launch {
            refreshing.value = true
            try {
                container.live.fetchStops(stopsToWatch(rules))
            } finally {
                refreshing.value = false
            }
        }
    }

    fun setActive(rule: AlertRule, active: Boolean) =
        update(rule.id) { it.withActive(active, System.currentTimeMillis()) }

    fun setAdvance(rule: AlertRule, minutes: Int) = update(rule.id) { current ->
        val config = container.configRepository.config.value.alerts
        if (minutes in config.minMinutesAhead..config.maxMinutesAhead) current.copy(minutesAhead = minutes) else current
    }

    fun setMode(rule: AlertRule, mode: AlertMode) = update(rule.id) { it.copy(mode = mode) }

    /** La lectura de la fila actual y el cambio se hacen juntos para preservar otras ediciones. */
    private fun update(id: String, transform: (AlertRule) -> AlertRule) {
        container.appScope.launch(start = CoroutineStart.UNDISPATCHED) {
            writes.withLock {
                container.database.withTransaction {
                    val dao = container.database.alerts()
                    val current = dao.findById(id)?.toDomain() ?: return@withTransaction
                    val updated = transform(current)
                    if (updated != current) dao.update(updated.toEntity())
                }
            }
        }
    }

    fun delete(rule: AlertRule): Deferred<AlertRule?> =
        container.appScope.async(start = CoroutineStart.UNDISPATCHED) {
            writes.withLock {
                container.database.withTransaction {
                    val dao = container.database.alerts()
                    val deleted = dao.findById(rule.id)?.toDomain() ?: return@withTransaction null
                    dao.delete(rule.id)
                    deleted
                }
            }
        }

    fun undoDelete(rule: AlertRule) = container.restoreAlert(rule)
}
