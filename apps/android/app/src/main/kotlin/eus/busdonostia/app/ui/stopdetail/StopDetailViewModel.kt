package eus.busdonostia.app.ui.stopdetail

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import eus.busdonostia.app.AppContainer
import eus.busdonostia.app.data.db.toggle
import eus.busdonostia.app.domain.ArrivalRow
import eus.busdonostia.app.domain.ArrivalsView
import eus.busdonostia.app.domain.Catalog
import eus.busdonostia.app.domain.Favorite
import eus.busdonostia.app.domain.FreshnessConfig
import eus.busdonostia.app.domain.arrivalRows
import eus.busdonostia.app.domain.FavoriteType
import eus.busdonostia.app.domain.StopFeed
import eus.busdonostia.app.domain.StopFeedStatus
import eus.busdonostia.app.domain.favoriteId
import eus.busdonostia.app.domain.normalizeLine
import eus.busdonostia.app.domain.sanitizeHighlightLine
import eus.busdonostia.app.domain.stopArrivalsView
import eus.busdonostia.app.domain.stopByCode
import eus.busdonostia.app.domain.stopLineIds
import eus.busdonostia.app.domain.toPublicLineId
import eus.busdonostia.app.domain.usableArrivals
import eus.busdonostia.app.ui.components.recentWalkingMinutesTo
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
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
    val frozenAtMs: Long? = null,
    val lastUpdatedMs: Long? = null,
    val walkMinutes: Int? = null,
    /** Atribución ODbL de las coordenadas (se usan en `Cómo llegar`). */
    val coordinatesAttribution: String? = null,
)

private data class FeedState(
    val latest: StopFeed?,
    val lastValid: StopFeed?,
    val refreshing: Boolean,
    val selectedLine: String?,
)

/** A05. [highlightLine]: línea con la que se llega desde un itinerario o un favorito parada+línea. */
class StopDetailViewModel(
    private val container: AppContainer,
    private val stopId: String,
    highlightLine: String?,
) : ViewModel() {
    private val latest = MutableStateFlow<StopFeed?>(null)
    private val lastValid = MutableStateFlow<StopFeed?>(null)
    private val refreshing = MutableStateFlow(false)
    private val walkMinutes = MutableStateFlow<Int?>(null)
    private val selectedLine = MutableStateFlow(highlightLine?.let(::normalizeLine))
    private val fetchLock = Mutex()

    private val feedState = combine(latest, lastValid, refreshing, selectedLine, ::FeedState)
    private val timeAndConfig = combine(
        container.ticker.now,
        container.configRepository.config,
    ) { nowMs, cfg -> nowMs to cfg }

    val state: StateFlow<StopDetailUiState> = combine(
        container.catalog,
        feedState,
        timeAndConfig,
        container.favorites,
        walkMinutes,
    ) { catalogResult, feed, (nowMs, cfg), favorites, walk ->
        buildState(catalogResult?.getOrNull(), feed, nowMs, cfg.freshness, favorites, walk)
    }.distinctUntilChanged().stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(),
        buildState(
            catalog = container.catalog.value?.getOrNull(),
            feed = FeedState(null, null, false, selectedLine.value),
            nowMs = container.ticker.now.value,
            freshness = container.configRepository.config.value.freshness,
            favorites = container.favorites.value,
        ),
    )

    private fun buildState(
        catalog: Catalog?,
        feed: FeedState,
        nowMs: Long,
        freshness: FreshnessConfig,
        favorites: List<Favorite>,
        walk: Int? = null,
    ): StopDetailUiState {
        val stop = container.catalogIndex?.stop(stopId)
        val valid = feed.lastValid
        val starredLines = favorites
            .filter { it.type == FavoriteType.STOP_LINE && it.stopId == stopId }
            .mapNotNullTo(HashSet()) { it.lineId }
        val lineIds = catalog?.let { stopLineIds(it, stopId, valid?.arrivals.orEmpty()) }.orEmpty()
        // Deep link externo (A5-12): el resalte solo vale si es una línea real de esta parada.
        val selected = sanitizeHighlightLine(
            lineIds,
            feed.selectedLine?.let { line -> catalog?.toPublicLineId(line, stopId) ?: line },
        )
        val frozenAtMs = valid?.takeIf { it.status == StopFeedStatus.OK }?.fetchedAtMs
            ?.takeIf { nowMs - it > freshness.staleMaxSec * 1_000L }
        val liveView = stopArrivalsView(feed.latest, valid, nowMs, freshness)
        val view = if (liveView == ArrivalsView.Error && frozenAtMs != null) {
            // La caché caducada solo se conserva para mostrar horas congeladas en esta pantalla.
            stopArrivalsView(valid, valid, nowMs, freshness)
        } else {
            liveView
        }
        val arrivals = arrivalRows(usableArrivals(view), selected, frozenAtMs ?: nowMs)
        val following = arrivals.drop(1).sortedByDescending { it.arrival.lineId in starredLines }
        return StopDetailUiState(
            stopId = stopId,
            notFound = catalog != null && stop == null,
            name = stop?.desc ?: valid?.stopName,
            lat = stop?.lat,
            lon = stop?.lon,
            lineIds = lineIds.sortedByDescending { it in starredLines },
            selectedLine = selected,
            view = view,
            rows = arrivals.take(1) + following,
            refreshing = feed.refreshing,
            starred = favorites.any { it.id == favoriteId(FavoriteType.STOP, stopId, null) },
            frozenAtMs = frozenAtMs,
            lastUpdatedMs = valid?.fetchedAtMs,
            walkMinutes = walk,
            coordinatesAttribution = catalog?.coordinates?.attribution,
        )
    }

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
            walkMinutes.value = container.recentWalkingMinutesTo(stopId)
            fetch(reuseRecent = true)
            delay(container.configRepository.pollingConfig.value.foregroundVisibleSec * 1_000L)
        }
    }

    fun refresh() {
        if (state.value.notFound) return
        viewModelScope.launch { fetch() }
    }

    /** [reuseRecent]: sondeo periódico, que reutiliza lo que el motor acaba de consultar; `Reintentar` siempre pide. */
    private suspend fun fetch(reuseRecent: Boolean = false) = fetchLock.withLock {
        // Parada inexistente (A5-12): nunca consultar la API por un stopId inventado en un deep link.
        val catalogResult = container.catalog.value
        if (catalogResult?.isSuccess == true && catalogResult.getOrNull()?.stopByCode(stopId) == null) return@withLock
        refreshing.value = true
        try {
            val feed = if (reuseRecent) container.live.pollStop(stopId) else container.live.fetchStop(stopId)
            latest.value = feed
            if (feed.status != StopFeedStatus.API_ERROR) lastValid.value = feed
        } finally {
            refreshing.value = false
        }
    }

    fun selectLine(lineId: String?) {
        selectedLine.value = lineId
    }

    fun toggleStopStar() {
        container.appScope.launch {
            container.database.favorites().toggle(FavoriteType.STOP, stopId, null, System.currentTimeMillis())
        }
    }
}
