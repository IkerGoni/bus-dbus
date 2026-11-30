package eus.busdonostia.app.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import eus.busdonostia.app.AppContainer
import eus.busdonostia.app.data.live.StopFeeds
import eus.busdonostia.app.data.live.feedView
import eus.busdonostia.app.domain.AlertItem
import eus.busdonostia.app.domain.AlertRule
import eus.busdonostia.app.domain.Arrival
import eus.busdonostia.app.domain.ArrivalRow
import eus.busdonostia.app.domain.ArrivalsView
import eus.busdonostia.app.domain.Catalog
import eus.busdonostia.app.domain.CatalogLine
import eus.busdonostia.app.domain.CatalogStop
import eus.busdonostia.app.domain.DegradedReason
import eus.busdonostia.app.domain.Favorite
import eus.busdonostia.app.domain.FreshnessConfig
import eus.busdonostia.app.domain.FreshnessLevel
import eus.busdonostia.app.domain.UiLimitsConfig
import eus.busdonostia.app.domain.StopFeedStatus
import eus.busdonostia.app.domain.arrivalRows
import eus.busdonostia.app.domain.filterArrivals
import eus.busdonostia.app.domain.computeFreshness
import eus.busdonostia.app.domain.nextAlert
import eus.busdonostia.app.domain.remainingMinutes
import eus.busdonostia.app.domain.searchLines
import eus.busdonostia.app.domain.searchStops
import eus.busdonostia.app.domain.usableArrivals
import eus.busdonostia.app.ui.alerts.alertItems
import eus.busdonostia.app.ui.alerts.pollStops
import eus.busdonostia.app.ui.components.SharedOrigins
import eus.busdonostia.app.ui.components.recentWalkingMinutesTo
import eus.busdonostia.app.ui.stops.StopRow
import eus.busdonostia.app.ui.stops.favoriteRows
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import eus.busdonostia.app.engine.MonitoringStatus
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class FavoriteStopCard(
    val row: StopRow,
    /** Vista de 5 estados de la parada. */
    val view: ArrivalsView,
    /** Próximas salidas, limitadas a `homeFavoriteMaxArrivals` por línea. */
    val arrivals: List<Arrival>,
    /** Filas precalculadas con `minutes` restantes para aislar `nowMs` del `HomeUiState`. */
    val rows: List<ArrivalRow> = emptyList(),
    val frozenAtMs: Long? = null,
) {
    val key: String get() = SharedOrigins.favorite(row.stopId, row.favoriteLineId)
}

data class HomeUiState(
    /** null = cargando el catálogo; false = no se pudo leer. */
    val catalogReady: Boolean? = null,
    val alertsLoaded: Boolean = false,
    val nextAlert: AlertItem? = null,
    val nextAlertView: ArrivalsView? = null,
    val favorites: List<FavoriteStopCard> = emptyList(),
    val query: String = "",
    val stopResults: List<CatalogStop> = emptyList(),
    val lineResults: List<CatalogLine> = emptyList(),
    val refreshing: Boolean = false,
    val nextAlertFrozenAtMs: Long? = null,
) {
    val loading: Boolean get() = catalogReady == null || !alertsLoaded
    val isEmpty: Boolean get() = !loading && nextAlert == null && favorites.isEmpty()
}

/**
 * Orígenes de shared element de las tarjetas visibles en Inicio (próximo aviso + favoritas).
 * Función pura: permite comprobar que ninguna clave colisiona cuando varias tarjetas de la
 * misma parada se ven a la vez.
 */
fun homeSharedOrigins(state: HomeUiState): List<String> = buildList {
    state.nextAlert?.let { add(SharedOrigins.NEXT_ALERT) }
    state.favorites.forEach { add(it.key) }
}

/** Paradas favoritas (STOP y STOP_LINE) con sus próximas llegadas en vivo. */
fun favoriteCards(
    catalog: Catalog,
    favorites: List<Favorite>,
    feeds: Map<String, StopFeeds>,
    nowMs: Long,
    freshnessConfig: FreshnessConfig = FreshnessConfig(),
    uiLimitsConfig: UiLimitsConfig = UiLimitsConfig(),
): List<FavoriteStopCard> =
    favoriteRows(catalog, favorites).map { row ->
        val view = favoriteFeedView(feeds, row.stopId, nowMs, freshnessConfig)
        val frozenAtMs = frozenFeedTimestamp(view, nowMs, freshnessConfig)
        val displayNowMs = frozenAtMs ?: nowMs
        val arrivals = filterArrivals(usableArrivals(view), row.favoriteLineId)
            .sortedBy { remainingMinutes(it, displayNowMs) }
            .groupBy { it.lineId }
            .values
            .flatMap { it.take(uiLimitsConfig.homeFavoriteMaxArrivals) }
        FavoriteStopCard(
            row = row,
            view = view,
            arrivals = arrivals,
            rows = arrivalRows(arrivals, lineId = null, nowMs = displayNowMs),
            frozenAtMs = frozenAtMs,
        )
    }

/** Permite leer una hora congelada aunque haya fallado el último refresco. */
private fun favoriteFeedView(
    feeds: Map<String, StopFeeds>,
    stopId: String,
    nowMs: Long,
    freshness: FreshnessConfig,
): ArrivalsView {
    val view = feedView(feeds, stopId, nowMs, freshness)
    val lastValid = feeds[stopId]?.lastValid
    return if (view == ArrivalsView.Error && lastValid?.status == StopFeedStatus.OK) {
        ArrivalsView.Degraded(DegradedReason.STALE, lastValid.arrivals, lastValid.notice, lastValid.fetchedAtMs)
    } else {
        view
    }
}

private fun frozenFeedTimestamp(view: ArrivalsView?, nowMs: Long, freshness: FreshnessConfig): Long? =
    (view as? ArrivalsView.Degraded)?.takeIf {
        it.reason == DegradedReason.STALE && computeFreshness(it.fetchedAtMs, nowMs, freshness) == FreshnessLevel.EXPIRED
    }?.fetchedAtMs

private data class Inputs(val favorites: List<Favorite>, val alerts: List<AlertRule>?, val query: String, val refreshing: Boolean)

/** A01 · Inicio. */
class HomeViewModel(private val container: AppContainer) : ViewModel() {
    private val query = MutableStateFlow("")
    private val refreshing = MutableStateFlow(false)
    private val inputs = combine(container.favorites, container.alerts, query, refreshing, ::Inputs)
    private val liveAndConfig = combine(
        container.live.feeds,
        container.ticker.now,
        container.configRepository.config,
    ) { feeds, nowMs, cfg -> Triple(feeds, nowMs, cfg) }

    val state: StateFlow<HomeUiState> = combine(
        container.catalog,
        inputs,
        liveAndConfig,
        container.monitoringStore.status,
    ) { catalogResult, input, (feeds, nowMs, cfg), monitoring ->
        val catalog = catalogResult?.getOrNull()
        if (catalog == null) {
            return@combine HomeUiState(catalogReady = catalogResult?.let { false }, query = input.query)
        }
        val next = input.alerts?.takeIf { monitoring == MonitoringStatus.Watching }
            ?.let { nextAlert(alertItems(it, feeds, nowMs, cfg.freshness, cfg.alerts)) }
        val nextView = next?.let { feedView(feeds, it.rule.stopId, nowMs, cfg.freshness) }
        val searchLimit = cfg.uiLimits.homeSearchLimit
        HomeUiState(
            catalogReady = true,
            alertsLoaded = input.alerts != null,
            nextAlert = next,
            nextAlertView = nextView,
            nextAlertFrozenAtMs = frozenFeedTimestamp(nextView, nowMs, cfg.freshness),
            favorites = favoriteCards(catalog, input.favorites, feeds, nowMs, cfg.freshness, cfg.uiLimits),
            query = input.query,
            stopResults = searchStops(catalog, input.query, limit = searchLimit),
            lineResults = searchLines(catalog, input.query, limit = searchLimit),
            refreshing = input.refreshing,
        )
    }.distinctUntilChanged().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), HomeUiState())

    /** El ciclo de vida de Inicio cancela la consulta al plegar, buscar o salir de la pantalla. */
    suspend fun pollWhileVisible(expandedStopId: String) = container.pollStops(flowOf(setOf(expandedStopId)))

    suspend fun walkingMinutesTo(stopId: String): Int? = container.recentWalkingMinutesTo(stopId)

    fun refresh(expandedStopId: String?) {
        if (expandedStopId == null) return
        viewModelScope.launch {
            refreshing.value = true
            try {
                container.live.fetchStops(setOf(expandedStopId))
            } finally {
                refreshing.value = false
            }
        }
    }

    fun onQueryChange(value: String) {
        query.value = value
    }
}
