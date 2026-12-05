package eus.busdonostia.app.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import eus.busdonostia.app.AppContainer
import eus.busdonostia.app.data.config.ApiConfig
import eus.busdonostia.app.data.db.toggle
import eus.busdonostia.app.data.live.StopFeeds
import eus.busdonostia.app.data.live.feedView
import eus.busdonostia.app.data.live.freshnessWakeFlow
import eus.busdonostia.app.domain.AlertItem
import eus.busdonostia.app.domain.AlertRule
import eus.busdonostia.app.domain.AlertTriggerPreview
import eus.busdonostia.app.domain.AlertsConfig
import eus.busdonostia.app.domain.Arrival
import eus.busdonostia.app.domain.ArrivalDisplayConfig
import eus.busdonostia.app.domain.ArrivalRow
import eus.busdonostia.app.domain.ArrivalsView
import eus.busdonostia.app.domain.Catalog
import eus.busdonostia.app.domain.CatalogLine
import eus.busdonostia.app.domain.CatalogStop
import eus.busdonostia.app.domain.Favorite
import eus.busdonostia.app.domain.FavoriteType
import eus.busdonostia.app.domain.FreshnessConfig
import eus.busdonostia.app.domain.Ticker
import eus.busdonostia.app.domain.UiLimitsConfig
import eus.busdonostia.app.domain.arrivalRows
import eus.busdonostia.app.domain.computeAlertTriggerPreview
import eus.busdonostia.app.domain.filterArrivals
import eus.busdonostia.app.domain.isActiveGroup
import eus.busdonostia.app.domain.nearbyStops
import eus.busdonostia.app.domain.sortAlerts
import eus.busdonostia.app.domain.normalizeLine
import eus.busdonostia.app.domain.remainingMinutes
import eus.busdonostia.app.domain.searchLines
import eus.busdonostia.app.domain.searchStops
import eus.busdonostia.app.domain.usableArrivals
import eus.busdonostia.app.ui.alerts.alertItems
import eus.busdonostia.app.ui.alerts.pollStops
import eus.busdonostia.app.ui.alerts.setAlertActive
import eus.busdonostia.app.ui.alerts.updateAlert
import eus.busdonostia.app.domain.ClockDriftDiagnostic
import eus.busdonostia.app.ui.components.SharedOrigins
import eus.busdonostia.app.ui.components.recentWalkingMinutesTo
import eus.busdonostia.app.engine.MonitoringStatus
import eus.busdonostia.app.ui.stops.StopRow
import eus.busdonostia.app.ui.stops.favoriteRows
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.dropWhile
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

data class FavoriteStopCard(
    val row: StopRow,
    /** Vista de 5 estados de la parada. */
    val view: ArrivalsView,
    /** Próximas llegadas (de su línea si es parada+línea), como mucho `homeFavoriteMaxArrivals`. */
    val arrivals: List<Arrival>,
    /** Filas precalculadas con `minutes` restantes para aislar `nowMs` del `HomeUiState`. */
    val rows: List<ArrivalRow> = emptyList(),
    /** Reservado para horas congeladas. Siempre null: los datos caducados pasan a `Error`. */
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
    val nextAlertTriggerPreview: AlertTriggerPreview = AlertTriggerPreview.NoEta,
    /** Avisos activos por `(stopId, lineId)` para abrir la hoja en `Edit` al tocar la campana. */
    val activeAlertsByStopAndLine: Map<Pair<String, String>, AlertRule> = emptyMap(),
    val favorites: List<FavoriteStopCard> = emptyList(),
    val query: String = "",
    val stopResults: List<CatalogStop> = emptyList(),
    val lineResults: List<CatalogLine> = emptyList(),
    val refreshing: Boolean = false,
    /** Reservado para horas congeladas del próximo aviso. Siempre null por la política de frescura. */
    val nextAlertFrozenAtMs: Long? = null,
    val clockDriftDetected: Boolean = false,
    val freshnessConfig: FreshnessConfig = FreshnessConfig(),
    val arrivalDisplayConfig: ArrivalDisplayConfig = ArrivalDisplayConfig(),
    val homeExpandedFavoritesMax: Int = UiLimitsConfig().homeExpandedFavoritesMax,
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
        val view = feedView(feeds, row.stopId, nowMs, freshnessConfig)
        val arrivals = filterArrivals(usableArrivals(view), row.favoriteLineId)
            .sortedBy { remainingMinutes(it, nowMs) }
            // Hasta `homeFavoriteMaxArrivals` salidas por línea (cada línea con sus propias próximas).
            .groupBy { it.lineId }
            .values
            .flatMap { it.take(uiLimitsConfig.homeFavoriteMaxArrivals) }
        FavoriteStopCard(
            row = row,
            view = view,
            arrivals = arrivals,
            rows = arrivalRows(arrivals, lineId = null, nowMs = nowMs),
        )
    }

/** Estado derivado de A01 a partir del feed vivo compartido (`LiveRepository.feeds`). */
internal fun homeUiState(
    catalogResult: Result<Catalog>?,
    favorites: List<Favorite>,
    alerts: List<AlertRule>?,
    feeds: Map<String, StopFeeds>,
    nowMs: Long,
    freshnessConfig: FreshnessConfig = FreshnessConfig(),
    alertsConfig: AlertsConfig = AlertsConfig(),
    arrivalDisplayConfig: ArrivalDisplayConfig = ArrivalDisplayConfig(),
    uiLimitsConfig: UiLimitsConfig = UiLimitsConfig(),
    query: String = "",
    refreshing: Boolean = false,
    monitoringActive: Boolean = true,
    clockDriftDetected: Boolean = false,
): HomeUiState {
    val catalog = catalogResult?.getOrNull()
    if (catalog == null) {
        return HomeUiState(catalogReady = catalogResult?.let { false }, query = query)
    }
    val items = alerts?.let { alertItems(it, feeds, nowMs, freshnessConfig, alertsConfig) }.orEmpty()
    // «Tu próximo aviso» solo mientras el motor vigila de verdad; si se interrumpió, lo explica Mis avisos.
    val upcoming = if (monitoringActive) sortAlerts(items).asSequence()
        .filter { isActiveGroup(it.status) }
        .map { it to computeAlertTriggerPreview(it.nextArrival, it.rule.minutesAhead, nowMs, alertsConfig) }
        .minByOrNull { (_, preview) ->
            when (preview) {
                is AlertTriggerPreview.ImmediateOnSave -> nowMs
                is AlertTriggerPreview.Scheduled -> preview.triggerAtMs
                AlertTriggerPreview.NoEta -> Long.MAX_VALUE
            }
        } else null
    val next = upcoming?.first
    val nextPreview = upcoming?.second ?: AlertTriggerPreview.NoEta
    val activeByStopAndLine = items
        .filter { isActiveGroup(it.status) }
        .associate { (it.rule.stopId to normalizeLine(it.rule.lineId)) to it.rule }
    val searchLimit = uiLimitsConfig.homeSearchLimit
    return HomeUiState(
        catalogReady = true,
        alertsLoaded = alerts != null,
        nextAlert = next,
        nextAlertView = next?.let { feedView(feeds, it.rule.stopId, nowMs, freshnessConfig) },
        nextAlertTriggerPreview = nextPreview,
        activeAlertsByStopAndLine = activeByStopAndLine,
        favorites = favoriteCards(catalog, favorites, feeds, nowMs, freshnessConfig, uiLimitsConfig),
        query = query,
        stopResults = searchStops(catalog, query, limit = searchLimit),
        lineResults = searchLines(catalog, query, limit = searchLimit),
        refreshing = refreshing,
        clockDriftDetected = clockDriftDetected,
        freshnessConfig = freshnessConfig,
        arrivalDisplayConfig = arrivalDisplayConfig,
        homeExpandedFavoritesMax = uiLimitsConfig.homeExpandedFavoritesMax,
    )
}

private data class Inputs(val favorites: List<Favorite>, val alerts: List<AlertRule>?, val query: String, val refreshing: Boolean)

/** A01 · Inicio. */
class HomeViewModel internal constructor(
    private val catalog: StateFlow<Result<Catalog>?>,
    private val favorites: StateFlow<List<Favorite>>,
    private val alerts: StateFlow<List<AlertRule>?>,
    private val feeds: StateFlow<Map<String, StopFeeds>>,
    private val ticker: Ticker,
    private val config: StateFlow<ApiConfig>,
    private val pollWatched: suspend (Flow<Set<String>>) -> Unit,
    private val fetchStops: suspend (Set<String>) -> Unit,
    private val pauseAlert: (AlertRule) -> Unit,
    private val undoPauseAlert: (AlertRule) -> Unit,
    private val toggleFavorite: suspend (FavoriteType, String, String?, Long) -> Unit,
    private val appScope: CoroutineScope,
    private val monitoring: StateFlow<MonitoringStatus> = MutableStateFlow(MonitoringStatus.Watching),
    private val walkingMinutes: suspend (String) -> Int? = { null },
    private val locate: suspend () -> Pair<Double, Double>? = { null },
    private val clockDrift: StateFlow<ClockDriftDiagnostic?> = MutableStateFlow(null),
) : ViewModel() {
    constructor(container: AppContainer) : this(
        catalog = container.catalog,
        favorites = container.favorites,
        alerts = container.alerts,
        feeds = container.live.feeds,
        ticker = container.ticker,
        config = container.configRepository.config,
        pollWatched = { watchedStops -> container.pollStops(watchedStops) },
        fetchStops = { stops -> container.live.fetchStops(stops) },
        pauseAlert = { rule ->
            container.settings.clearExpectedImmediateAlert(rule.id)
            container.setAlertActive(rule, false)
        },
        undoPauseAlert = container::updateAlert,
        toggleFavorite = { type, stopId, lineId, atMs -> container.database.favorites().toggle(type, stopId, lineId, atMs) },
        appScope = container.appScope,
        monitoring = container.monitoringStore.status,
        walkingMinutes = { container.recentWalkingMinutesTo(it) },
        locate = {
            container.location.current()?.let { it.latitude to it.longitude }
        },
        clockDrift = container.clockDrift,
    )

    private val query = MutableStateFlow("")
    private val refreshing = MutableStateFlow(false)
    private val inputs = combine(favorites, alerts, query, refreshing, ::Inputs)
    private val freshnessConfigFlow = config.map { it.freshness }.distinctUntilChanged()
    private val freshnessWake = freshnessWakeFlow(
        entries = feeds.map { it.values },
        freshnessConfig = freshnessConfigFlow,
        currentTimeMs = ticker::currentTimeMs,
    )
    private val liveAndConfig = combine(
        feeds,
        ticker.now,
        freshnessWake,
        config,
    ) { allFeeds, tickNowMs, wakeNowMs, cfg ->
        Triple(allFeeds, maxOf(tickNowMs, wakeNowMs, ticker.currentTimeMs()), cfg)
    }

    private fun currentState(): HomeUiState = homeUiState(
        catalogResult = catalog.value,
        favorites = favorites.value,
        alerts = alerts.value,
        feeds = feeds.value,
        nowMs = ticker.currentTimeMs(),
        freshnessConfig = config.value.freshness,
        alertsConfig = config.value.alerts,
        arrivalDisplayConfig = config.value.arrivalDisplay,
        uiLimitsConfig = config.value.uiLimits,
        query = query.value,
        refreshing = refreshing.value,
        monitoringActive = monitoring.value == MonitoringStatus.Watching,
        clockDriftDetected = clockDrift.value != null,
    )

    private val _state = MutableStateFlow(currentState())
    val state: StateFlow<HomeUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            _state.subscriptionCount
                .map { it > 0 }
                .distinctUntilChanged()
                .dropWhile { !it }
                .collectLatest { active ->
                    if (active) {
                        _state.value = currentState()
                        combine(
                            catalog,
                            inputs,
                            liveAndConfig,
                            monitoring,
                            clockDrift,
                        ) { catalogResult, input, (allFeeds, nowMs, cfg), monitoringStatus, drift ->
                            homeUiState(
                                catalogResult = catalogResult,
                                favorites = input.favorites,
                                alerts = input.alerts,
                                feeds = allFeeds,
                                nowMs = nowMs,
                                freshnessConfig = cfg.freshness,
                                alertsConfig = cfg.alerts,
                                arrivalDisplayConfig = cfg.arrivalDisplay,
                                uiLimitsConfig = cfg.uiLimits,
                                query = input.query,
                                refreshing = input.refreshing,
                                monitoringActive = monitoringStatus == MonitoringStatus.Watching,
                                clockDriftDetected = drift != null,
                            )
                        }.distinctUntilChanged().collect { _state.value = it }
                    } else {
                        // Sin suscriptores: no retener llegadas ni avisos potencialmente expirados en el StateFlow.
                        _state.value = HomeUiState()
                    }
                }
        }
    }

    /**
     * Sondeo de la favorita desplegada mientras la pantalla está visible; el ciclo de vida de
     * Inicio lo cancela al plegar, buscar o salir. El próximo aviso lo mantiene fresco el motor.
     */
    suspend fun pollWhileVisible(expandedStopId: String) = pollWatched(flowOf(setOf(expandedStopId)))

    suspend fun closestStop(): CatalogStop? = withContext(Dispatchers.IO) {
        val loaded = catalog.value?.getOrNull() ?: return@withContext null
        val (lat, lon) = locate() ?: return@withContext null
        nearbyStops(loaded, lat, lon, limit = config.value.uiLimits.homeNearbyStopsLimit, geoConfig = config.value.geo)
            .firstOrNull()?.stop
    }

    suspend fun walkingMinutesTo(stopId: String): Int? = walkingMinutes(stopId)

    /** Pull-to-refresh y `Reintentar` de la favorita desplegada. */
    fun refresh(expandedStopId: String?) {
        if (expandedStopId == null) return
        viewModelScope.launch {
            refreshing.value = true
            try {
                fetchStops(setOf(expandedStopId))
            } finally {
                refreshing.value = false
            }
        }
    }

    fun onQueryChange(value: String) {
        query.value = value
    }

    /** Pausar real: `active = false`. El Snackbar ofrece [undoPause]. */
    fun pause(rule: AlertRule) = pauseAlert(rule)

    fun undoPause(previous: AlertRule) = undoPauseAlert(previous)

    fun unstar(row: StopRow) {
        val type = if (row.favoriteLineId != null) FavoriteType.STOP_LINE else FavoriteType.STOP
        appScope.launch {
            toggleFavorite(type, row.stopId, row.favoriteLineId, ticker.currentTimeMs())
        }
    }
}
