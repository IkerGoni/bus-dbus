package eus.busdonostia.app.ui.stopdetail

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import eus.busdonostia.app.AppContainer
import eus.busdonostia.app.data.config.ApiConfig
import eus.busdonostia.app.data.db.toggle
import eus.busdonostia.app.data.live.StopFeeds
import eus.busdonostia.app.data.live.feedView
import eus.busdonostia.app.data.live.freshnessWakeFlow
import eus.busdonostia.app.domain.AlertRule
import eus.busdonostia.app.domain.AlertsConfig
import eus.busdonostia.app.domain.Arrival
import eus.busdonostia.app.domain.ArrivalDisplayConfig
import eus.busdonostia.app.domain.ArrivalRow
import eus.busdonostia.app.domain.ArrivalsView
import eus.busdonostia.app.domain.Catalog
import eus.busdonostia.app.domain.Favorite
import eus.busdonostia.app.domain.FavoriteType
import eus.busdonostia.app.domain.FreshnessConfig
import eus.busdonostia.app.domain.StopFeed
import eus.busdonostia.app.domain.Ticker
import eus.busdonostia.app.domain.UNKNOWN_DESTINATION
import eus.busdonostia.app.domain.alertItem
import eus.busdonostia.app.domain.arrivalRows
import eus.busdonostia.app.domain.destinationsMatch
import eus.busdonostia.app.domain.favoriteId
import eus.busdonostia.app.domain.isActiveGroup
import eus.busdonostia.app.domain.normalizeLine
import eus.busdonostia.app.domain.sanitizeHighlightLine
import eus.busdonostia.app.domain.stopByCode
import eus.busdonostia.app.domain.stopLineIds
import eus.busdonostia.app.domain.toPublicLineId
import eus.busdonostia.app.domain.usableArrivals
import eus.busdonostia.app.ui.components.ArrivalDisplayFormatter
import eus.busdonostia.app.ui.components.recentWalkingMinutesTo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.dropWhile
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class StopDetailUiState(
    val stopId: String,
    /** Nombre del catálogo o, si no está, el que da la API; null mientras no se sepa. */
    val name: String? = null,
    /** Catálogo cargado y la parada no existe (p. ej. deep link externo, A5-12): sin consulta ni favoritos. */
    val notFound: Boolean = false,
    val lat: Double? = null,
    val lon: Double? = null,
    /** Líneas reales de la parada (catálogo + vistas en vivo), en código público. */
    val lineIds: List<String> = emptyList(),
    /** Chip seleccionado; null = `Todas`. */
    val selectedLine: String? = null,
    val view: ArrivalsView = ArrivalsView.Loading,
    /**
     * Llegadas de [view] de la línea elegida con sus minutos. Sin la hora en el estado:
     * con el reloj de 1 s, el estado solo cambia cuando cambia un minuto mostrado (H10).
     */
    val rows: List<ArrivalRow> = emptyList(),
    val refreshing: Boolean = false,
    val starred: Boolean = false,
    /** ★ parada+línea de [selectedLine]. */
    val lineStarred: Boolean = false,
    /** Líneas guardadas como favorita parada+línea en esta parada (★ de cada llegada). */
    val starredLines: Set<String> = emptySet(),
    /**
     * Reservado para horas congeladas. Siempre null: por la política de frescura, los datos
     * caducados pasan a `Error` y no se muestran como llegadas.
     */
    val frozenAtMs: Long? = null,
    /** Hora de la última respuesta válida de Dbus para esta parada (cabecera «Actualizado»). */
    val lastUpdatedMs: Long? = null,
    /** Minutos a pie desde la última ubicación reciente (solo en memoria, nunca persistida). */
    val walkMinutes: Int? = null,
    /** Avisos activos de esta parada indexados por código público de línea (campana activa → Edit). */
    val activeAlertsByLine: Map<String, AlertRule> = emptyMap(),
    val freshnessConfig: FreshnessConfig = FreshnessConfig(),
    val arrivalDisplayConfig: ArrivalDisplayConfig = ArrivalDisplayConfig(),
    val clockDriftMaxMinutes: Int = FreshnessConfig().clockDriftMaxMinutes,
    val clockTimeZoneId: String = FreshnessConfig().clockTimeZoneId,
)

/** Solo muestra la barra de filtros cuando la parada tiene al menos dos líneas distintas (P1-5). */
internal fun shouldShowLineFilters(lineIds: List<String>): Boolean = lineIds.size > 1

/** `True` para las llegadas en `actionableMin` minutos o menos: único caso con énfasis de color (P1-5). */
internal fun isEmphasizedArrival(
    minutes: Int,
    config: ArrivalDisplayConfig = ArrivalDisplayConfig(),
): Boolean = minutes <= config.actionableMin

/** Busca el aviso activo de una línea en el mapa del estado tolerando normalización. */
internal fun activeAlertForLine(
    activeAlertsByLine: Map<String, AlertRule>,
    lineId: String,
): AlertRule? = activeAlertsByLine[normalizeLine(lineId)] ?: activeAlertsByLine[lineId]

/** Destino efectivo del filtro de un aviso; `null` si aplica a cualquier destino. */
internal fun alertFilterDestination(alert: AlertRule): String? =
    alert.destination?.trim()?.takeIf { it.isNotEmpty() && !destinationsMatch(it, UNKNOWN_DESTINATION) }

/** `True` si el destino de [arrival] es compatible con el filtro de [alert] (o si el aviso no filtra destino). */
internal fun alertMatchesRowDestination(alert: AlertRule, arrival: Arrival): Boolean {
    val filterDestination = alertFilterDestination(alert) ?: return true
    return destinationsMatch(arrival.destination, filterDestination)
}

/**
 * Aviso activo de [activeAlertsByLine] que realmente coincide con la línea y el destino de
 * [arrival] (coincidencia exacta normalizada o aviso sin filtro / marcador heredado).
 */
internal fun activeAlertForArrival(
    activeAlertsByLine: Map<String, AlertRule>,
    arrival: Arrival,
): AlertRule? = activeAlertForLine(activeAlertsByLine, arrival.lineId)
    ?.takeIf { alertMatchesRowDestination(it, arrival) }

/**
 * Claves de la primera llegada compatible con el aviso activo de cada línea (donde va la píldora
 * de antelación, P1-5). Si el aviso filtra destino y ninguna fila coincide, no coloca píldora.
 */
internal fun activeAlertPillRowKeys(
    rows: List<ArrivalRow>,
    activeAlertsByLine: Map<String, AlertRule>,
): Set<String> {
    val seenLines = HashSet<String>()
    val pillKeys = HashSet<String>()
    for (row in rows) {
        val lineKey = normalizeLine(row.arrival.lineId)
        if (lineKey in seenLines) continue
        if (activeAlertForArrival(activeAlertsByLine, row.arrival) != null) {
            seenLines.add(lineKey)
            pillKeys.add(row.key)
        }
    }
    return pillKeys
}

/** Fila preparada para pintar con su siguiente llegada («sig.») y objetivo de aviso. */
internal data class ArrivalRowDisplay(
    val row: ArrivalRow,
    val next: ArrivalRow?,
    val target: ArrivalRow?,
)

/**
 * Mismo sentido en detalle: alinea `firstRowKeysByDirection` y la búsqueda de «sig.» con el
 * contrato de identidad (`StopFeedParser` no normaliza `Arrival.lineId`, mientras el dominio usa
 * `normalizeLine`). No altera el helper compartido de `ArrivalDisplayFormatter`.
 */
internal fun sameDetailDirection(first: Arrival, other: Arrival): Boolean =
    normalizeLine(first.lineId) == normalizeLine(other.lineId) &&
        ((first.destination.isBlank() && other.destination.isBlank()) ||
            destinationsMatch(first.destination, other.destination))

/** Claves de la primera llegada visible de cada sentido (donde se evalúa si da tiempo a pie). */
internal fun firstRowKeysByDirection(rows: List<ArrivalRow>): Set<String> {
    val firstRows = ArrayList<ArrivalRow>()
    for (row in rows) {
        if (firstRows.none { sameDetailDirection(it.arrival, row.arrival) }) {
            firstRows.add(row)
        }
    }
    return firstRows.mapTo(HashSet()) { it.key }
}

/** Calcula «sig.» y objetivo de aviso para cada fila del detalle reutilizando `alertTarget`. */
internal fun buildArrivalRowDisplays(
    rows: List<ArrivalRow>,
    frozenAtMs: Long? = null,
    displayCfg: ArrivalDisplayConfig = ArrivalDisplayConfig(),
): List<ArrivalRowDisplay> = rows.mapIndexed { index, row ->
    val following = rows.asSequence().drop(index + 1)
        .filter { sameDetailDirection(row.arrival, it.arrival) }
    val next = following.firstOrNull()
    val eligibleNext = following.firstOrNull {
        ArrivalDisplayFormatter.alertTarget(it, null, displayCfg) == it
    }
    val target = (ArrivalDisplayFormatter.alertTarget(row, null, displayCfg) ?: eligibleNext)
        .takeIf { frozenAtMs == null }
    ArrivalRowDisplay(
        row = row,
        next = if (target == row) next else target ?: next,
        target = target,
    )
}

/**
 * Estado derivado de A05 a partir del feed vivo compartido (`LiveRepository.feeds`), el catálogo,
 * los favoritos y la hora actual. Los datos caducados pasan a `Error` y nunca alimentan filas ni chips.
 */
internal fun stopDetailUiState(
    stopId: String,
    catalogResult: Result<Catalog>?,
    entry: StopFeeds?,
    nowMs: Long,
    freshnessConfig: FreshnessConfig = FreshnessConfig(),
    alertsConfig: AlertsConfig = AlertsConfig(),
    arrivalDisplayConfig: ArrivalDisplayConfig = ArrivalDisplayConfig(),
    favorites: List<Favorite> = emptyList(),
    alerts: List<AlertRule> = emptyList(),
    selectedLine: String? = null,
    refreshing: Boolean = false,
    walkMinutes: Int? = null,
): StopDetailUiState {
    val catalog = catalogResult?.getOrNull()
    val stop = catalog?.stopByCode(stopId)
    val valid = entry?.lastValid
    val view = feedView(entry, nowMs, freshnessConfig)
    val usable = usableArrivals(view)
    val ids = favorites.map { it.id }.toSet()
    val starredLines = favorites
        .filter { it.type == FavoriteType.STOP_LINE && it.stopId == stopId }
        .mapNotNullTo(HashSet()) { it.lineId }
    val activeAlertsByLine = alerts
        .asSequence()
        .filter { it.stopId == stopId }
        .filter { rule -> isActiveGroup(alertItem(rule, usable, nowMs, alertsConfig).status) }
        .associateBy { normalizeLine(catalog?.toPublicLineId(it.lineId, stopId) ?: it.lineId) }
    // Las líneas favoritas de esta parada van primero en los chips y tras la primera llegada.
    val lineIds = catalog?.let { stopLineIds(it, stopId, usable) }.orEmpty().sortedByDescending { it in starredLines }
    // Deep link externo (A5-12): el resalte solo vale si es una línea real de esta parada.
    val selected = sanitizeHighlightLine(
        lineIds,
        selectedLine?.let { line -> catalog?.toPublicLineId(line, stopId) ?: line },
    )
    return StopDetailUiState(
        stopId = stopId,
        notFound = catalog != null && stop == null,
        name = stop?.desc ?: valid?.stopName,
        lat = stop?.lat,
        lon = stop?.lon,
        lineIds = lineIds,
        selectedLine = selected,
        view = view,
        rows = arrivalRows(usable, selected, nowMs).let { rows ->
            rows.take(1) + rows.drop(1).sortedByDescending { it.arrival.lineId in starredLines }
        },
        refreshing = refreshing,
        starred = favoriteId(FavoriteType.STOP, stopId, null) in ids,
        lineStarred = selected != null && favoriteId(FavoriteType.STOP_LINE, stopId, selected) in ids,
        starredLines = starredLines,
        lastUpdatedMs = valid?.fetchedAtMs,
        walkMinutes = walkMinutes,
        activeAlertsByLine = activeAlertsByLine,
        freshnessConfig = freshnessConfig,
        arrivalDisplayConfig = arrivalDisplayConfig,
        clockDriftMaxMinutes = freshnessConfig.clockDriftMaxMinutes,
        clockTimeZoneId = freshnessConfig.clockTimeZoneId,
    )
}

private data class FeedState(
    val entry: StopFeeds?,
    val refreshing: Boolean,
    val selectedLine: String?,
    val walkMinutes: Int?,
)

/** A05. [highlightLine]: línea con la que se llega desde un itinerario o un favorito parada+línea. */
class StopDetailViewModel internal constructor(
    private val stopId: String,
    highlightLine: String?,
    private val catalog: StateFlow<Result<Catalog>?>,
    private val feeds: StateFlow<Map<String, StopFeeds>>,
    private val ticker: Ticker,
    private val config: StateFlow<ApiConfig>,
    private val favorites: StateFlow<List<Favorite>>,
    private val pollStop: suspend (String) -> StopFeed,
    private val fetchStop: suspend (String) -> StopFeed,
    private val recordRecentStop: suspend (String, Long, Int) -> Unit,
    private val toggleFavorite: suspend (FavoriteType, String, String?, Long) -> Unit,
    private val appScope: CoroutineScope,
    private val walkingMinutesTo: suspend (String) -> Int? = { null },
    private val alerts: StateFlow<List<AlertRule>?> = MutableStateFlow(emptyList()),
) : ViewModel() {
    constructor(
        container: AppContainer,
        stopId: String,
        highlightLine: String?,
    ) : this(
        stopId = stopId,
        highlightLine = highlightLine,
        catalog = container.catalog,
        feeds = container.live.feeds,
        ticker = container.ticker,
        config = container.configRepository.config,
        favorites = container.favorites,
        pollStop = container.live::pollStop,
        fetchStop = container.live::fetchStop,
        recordRecentStop = { id, atMs, limit -> container.database.recentStops().record(id, atMs, limit) },
        toggleFavorite = { type, id, lineId, atMs -> container.database.favorites().toggle(type, id, lineId, atMs) },
        appScope = container.appScope,
        walkingMinutesTo = { container.recentWalkingMinutesTo(it) },
        alerts = container.alerts,
    )

    private val refreshing = MutableStateFlow(false)
    private val walkMinutes = MutableStateFlow<Int?>(null)
    private val selectedLine = MutableStateFlow(highlightLine?.let(::normalizeLine))
    private val fetchLock = Mutex()

    private val stopFeed = feeds
        .map { it[stopId] }
        .distinctUntilChanged()
    private val feedState = combine(stopFeed, refreshing, selectedLine, walkMinutes, ::FeedState)
    private val freshnessConfigFlow = config.map { it.freshness }.distinctUntilChanged()
    private val freshnessWake = freshnessWakeFlow(
        entries = stopFeed.map(::listOfNotNull),
        freshnessConfig = freshnessConfigFlow,
        currentTimeMs = ticker::currentTimeMs,
    )
    private val timeAndConfig = combine(
        ticker.now,
        freshnessWake,
        config,
    ) { tickNowMs, wakeNowMs, cfg ->
        maxOf(tickNowMs, wakeNowMs, ticker.currentTimeMs()) to cfg
    }

    private fun currentState(): StopDetailUiState = stopDetailUiState(
        stopId = stopId,
        catalogResult = catalog.value,
        entry = feeds.value[stopId],
        nowMs = ticker.currentTimeMs(),
        freshnessConfig = config.value.freshness,
        alertsConfig = config.value.alerts,
        arrivalDisplayConfig = config.value.arrivalDisplay,
        favorites = favorites.value,
        alerts = alerts.value.orEmpty(),
        selectedLine = selectedLine.value,
        refreshing = refreshing.value,
        walkMinutes = walkMinutes.value,
    )

    private val _state = MutableStateFlow(currentState())
    val state: StateFlow<StopDetailUiState> = _state.asStateFlow()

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
                            feedState,
                            timeAndConfig,
                            favorites,
                            alerts,
                        ) { catalogResult, feed, (nowMs, cfg), favs, allAlerts ->
                            stopDetailUiState(
                                stopId = stopId,
                                catalogResult = catalogResult,
                                entry = feed.entry,
                                nowMs = nowMs,
                                freshnessConfig = cfg.freshness,
                                alertsConfig = cfg.alerts,
                                arrivalDisplayConfig = cfg.arrivalDisplay,
                                favorites = favs,
                                alerts = allAlerts.orEmpty(),
                                selectedLine = feed.selectedLine,
                                refreshing = feed.refreshing,
                                walkMinutes = feed.walkMinutes,
                            )
                        }.distinctUntilChanged().collect { _state.value = it }
                    } else {
                        // Sin suscriptores: no retener llegadas potencialmente expiradas en el StateFlow.
                        _state.value = StopDetailUiState(stopId)
                    }
                }
        }
        appScope.launch {
            // No registrar como reciente una parada que no existe (A5-12).
            val loadedCatalog = catalog.first { it != null }?.getOrNull()
            if (loadedCatalog == null || loadedCatalog.stopByCode(stopId) != null) {
                recordRecentStop(stopId, ticker.currentTimeMs(), config.value.uiLimits.recentStopsLimit)
            }
        }
    }

    /** Sondeo mientras la pantalla está visible (la UI lo lanza con `repeatOnLifecycle(STARTED)`). */
    suspend fun pollWhileVisible() {
        while (true) {
            // Parada inexistente en el catálogo (A5-12): no consultar la API ni fingir un error de conexión.
            val catalogResult = catalog.value
            if (catalogResult?.isSuccess == true && catalogResult.getOrNull()?.stopByCode(stopId) == null) return
            walkMinutes.value = walkingMinutesTo(stopId)
            fetch(reuseRecent = true)
            delay(config.value.polling.foregroundVisibleSec * 1_000L)
        }
    }

    fun refresh() {
        if (state.value.notFound) return
        viewModelScope.launch { fetch() }
    }

    /** [reuseRecent]: sondeo periódico, que reutiliza lo que Inicio o el motor acaban de consultar; `Reintentar` siempre pide. */
    private suspend fun fetch(reuseRecent: Boolean = false) = fetchLock.withLock {
        // Parada inexistente (A5-12): nunca consultar la API por un stopId inventado en un deep link.
        val catalogResult = catalog.value
        if (catalogResult?.isSuccess == true && catalogResult.getOrNull()?.stopByCode(stopId) == null) return@withLock
        refreshing.value = true
        try {
            if (reuseRecent) pollStop(stopId) else fetchStop(stopId)
        } finally {
            refreshing.value = false
        }
    }

    fun selectLine(lineId: String?) {
        selectedLine.value = lineId
    }

    fun toggleStopStar() = toggle(FavoriteType.STOP, null)

    fun toggleLineStar() {
        state.value.selectedLine?.let(::toggleLineStar)
    }

    /** ★ de una llegada: favorita parada+línea. */
    fun toggleLineStar(lineId: String) = toggle(FavoriteType.STOP_LINE, lineId)

    private fun toggle(type: FavoriteType, lineId: String?) {
        appScope.launch {
            toggleFavorite(type, stopId, lineId, ticker.currentTimeMs())
        }
    }
}
