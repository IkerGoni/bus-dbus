package eus.busdonostia.app.ui.stopdetail

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import eus.busdonostia.app.AppContainer
import eus.busdonostia.app.data.db.toggle
import eus.busdonostia.app.data.live.StopFeeds
import eus.busdonostia.app.data.live.feedView
import eus.busdonostia.app.domain.ArrivalRow
import eus.busdonostia.app.domain.ArrivalsView
import eus.busdonostia.app.domain.Catalog
import eus.busdonostia.app.domain.Favorite
import eus.busdonostia.app.domain.FavoriteType
import eus.busdonostia.app.domain.FreshnessConfig
import eus.busdonostia.app.domain.arrivalRows
import eus.busdonostia.app.domain.favoriteId
import eus.busdonostia.app.domain.normalizeLine
import eus.busdonostia.app.domain.sanitizeHighlightLine
import eus.busdonostia.app.domain.stopByCode
import eus.busdonostia.app.domain.stopLineIds
import eus.busdonostia.app.domain.toPublicLineId
import eus.busdonostia.app.domain.usableArrivals
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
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
    val lineColors: Map<String, Int> = emptyMap(),
    /** Atribución ODbL de las coordenadas (se usan en `Cómo llegar`). */
    val coordinatesAttribution: String? = null,
)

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
    favorites: List<Favorite> = emptyList(),
    lineColors: Map<String, Int> = emptyMap(),
    selectedLine: String? = null,
    refreshing: Boolean = false,
): StopDetailUiState {
    val catalog = catalogResult?.getOrNull()
    val stop = catalog?.stopByCode(stopId)
    val valid = entry?.lastValid
    val view = feedView(entry, nowMs, freshnessConfig)
    val usable = usableArrivals(view)
    val ids = favorites.map { it.id }.toSet()
    val lineIds = catalog?.let { stopLineIds(it, stopId, usable) }.orEmpty()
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
        rows = arrivalRows(usable, selected, nowMs),
        refreshing = refreshing,
        starred = favoriteId(FavoriteType.STOP, stopId, null) in ids,
        lineStarred = selected != null && favoriteId(FavoriteType.STOP_LINE, stopId, selected) in ids,
        starredLines = favorites
            .filter { it.type == FavoriteType.STOP_LINE && it.stopId == stopId }
            .mapNotNullTo(HashSet()) { it.lineId },
        lineColors = lineColors,
        coordinatesAttribution = catalog?.coordinates?.attribution,
    )
}

private data class FeedState(
    val entry: StopFeeds?,
    val refreshing: Boolean,
    val selectedLine: String?,
)

/** A05. [highlightLine]: línea con la que se llega desde un itinerario o un favorito parada+línea. */
class StopDetailViewModel(
    private val container: AppContainer,
    private val stopId: String,
    highlightLine: String?,
) : ViewModel() {
    private val refreshing = MutableStateFlow(false)
    private val selectedLine = MutableStateFlow(highlightLine?.let(::normalizeLine))
    private val fetchLock = Mutex()

    private val stopFeed = container.live.feeds
        .map { it[stopId] }
        .distinctUntilChanged()
    private val feedState = combine(stopFeed, refreshing, selectedLine, ::FeedState)
    private val timeAndConfig = combine(
        container.ticker.now,
        container.configRepository.config,
    ) { nowMs, cfg -> nowMs to cfg }

    private val initialState = stopDetailUiState(
        stopId = stopId,
        catalogResult = container.catalog.value,
        entry = container.live.feeds.value[stopId],
        nowMs = container.ticker.now.value,
        freshnessConfig = container.configRepository.config.value.freshness,
        favorites = container.favorites.value,
        lineColors = container.lineColors.value,
        selectedLine = selectedLine.value,
        refreshing = refreshing.value,
    )

    val state: StateFlow<StopDetailUiState> = combine(
        container.catalog,
        feedState,
        timeAndConfig,
        container.favorites,
        container.lineColors,
    ) { catalogResult, feed, (nowMs, cfg), favorites, colors ->
        stopDetailUiState(
            stopId = stopId,
            catalogResult = catalogResult,
            entry = feed.entry,
            nowMs = nowMs,
            freshnessConfig = cfg.freshness,
            favorites = favorites,
            lineColors = colors,
            selectedLine = feed.selectedLine,
            refreshing = feed.refreshing,
        )
    }.distinctUntilChanged().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), initialState)

    init {
        container.appScope.launch {
            // No registrar como reciente una parada que no existe (A5-12).
            val catalog = container.catalog.first { it != null }?.getOrNull()
            if (catalog == null || catalog.stopByCode(stopId) != null) {
                container.database.recentStops().record(stopId, System.currentTimeMillis(), container.configRepository.config.value.uiLimits.recentStopsLimit)
            }
        }
    }

    /** Sondeo mientras la pantalla está visible (la UI lo lanza con `repeatOnLifecycle(STARTED)`). */
    suspend fun pollWhileVisible() {
        while (true) {
            // Parada inexistente en el catálogo (A5-12): no consultar la API ni fingir un error de conexión.
            val catalogResult = container.catalog.value
            if (catalogResult?.isSuccess == true && catalogResult.getOrNull()?.stopByCode(stopId) == null) return
            fetch(reuseRecent = true)
            delay(container.configRepository.pollingConfig.value.foregroundVisibleSec * 1_000L)
        }
    }

    fun refresh() {
        if (state.value.notFound) return
        viewModelScope.launch { fetch() }
    }

    /** [reuseRecent]: sondeo periódico, que reutiliza lo que Inicio o el motor acaban de consultar; `Reintentar` siempre pide. */
    private suspend fun fetch(reuseRecent: Boolean = false) = fetchLock.withLock {
        // Parada inexistente (A5-12): nunca consultar la API por un stopId inventado en un deep link.
        val catalogResult = container.catalog.value
        if (catalogResult?.isSuccess == true && catalogResult.getOrNull()?.stopByCode(stopId) == null) return@withLock
        refreshing.value = true
        try {
            if (reuseRecent) container.live.pollStop(stopId) else container.live.fetchStop(stopId)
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
        container.appScope.launch {
            container.database.favorites().toggle(type, stopId, lineId, System.currentTimeMillis())
        }
    }
}
