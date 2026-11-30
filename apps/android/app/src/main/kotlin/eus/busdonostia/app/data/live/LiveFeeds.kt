package eus.busdonostia.app.data.live

import eus.busdonostia.app.domain.ArrivalsView
import eus.busdonostia.app.domain.FreshnessConfig
import eus.busdonostia.app.domain.StopFeed
import eus.busdonostia.app.domain.StopFeedStatus
import eus.busdonostia.app.domain.stopArrivalsView
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.update

/** Último resultado de una parada, la última respuesta válida (no `API_ERROR`) y el historial acotado. */
data class StopFeeds(
    val latest: StopFeed,
    val lastValid: StopFeed?,
    val history: List<StopFeed> = emptyList(),
)

/**
 * Respuestas en vivo de `tiemposParada` de esta sesión, por parada, en memoria.
 * No es una caché de horarios: quien las pinta pasa por `stopArrivalsView`, que
 * marca como `degraded` o `error` lo que ha envejecido. Se pierde al cerrar el proceso.
 */
class LiveFeeds(
    private val historySize: () -> Int = { FreshnessConfig().liveFeedHistorySize },
) {
    private val _feeds = MutableStateFlow<Map<String, StopFeeds>>(emptyMap())
    val feeds: StateFlow<Map<String, StopFeeds>> = _feeds.asStateFlow()

    fun record(stopId: String, feed: StopFeed) {
        val maxHistory = historySize().coerceAtLeast(1)
        _feeds.update { all ->
            val previous = all[stopId]
            val previousValid = previous?.lastValid
            val valid = if (feed.status == StopFeedStatus.API_ERROR) previousValid else feed
            val history = (previous?.history.orEmpty() + feed).takeLast(maxHistory)
            all + (stopId to StopFeeds(feed, valid, history))
        }
    }
}

/** Vista de 5 estados de una parada a partir de lo consultado en esta sesión (null = aún nada). */
fun feedView(
    feeds: Map<String, StopFeeds>,
    stopId: String,
    nowMs: Long,
    freshnessConfig: FreshnessConfig = FreshnessConfig(),
): ArrivalsView = feedView(feeds[stopId], nowMs, freshnessConfig)

/** Vista de 5 estados para una entrada ya seleccionada de [LiveFeeds] (p. ej. detalle de parada). */
fun feedView(
    entry: StopFeeds?,
    nowMs: Long,
    freshnessConfig: FreshnessConfig = FreshnessConfig(),
): ArrivalsView {
    if (entry == null) return ArrivalsView.Loading
    return stopArrivalsView(entry.latest, entry.lastValid, nowMs, freshnessConfig)
}

/**
 * Próximo instante (epoch ms) en el que alguna entrada de [entries] cambia de `FRESH → STALE`
 * o de `STALE → EXPIRED` después de [nowMs]; null si todas están ya expiradas o sin dato válido.
 */
internal fun nextFreshnessDeadlineMs(
    entries: Collection<StopFeeds>,
    nowMs: Long,
    freshnessConfig: FreshnessConfig = FreshnessConfig(),
): Long? {
    val freshMaxSec = freshnessConfig.freshMaxSec.coerceAtLeast(0).toLong()
    val staleMaxSec = maxOf(freshMaxSec, freshnessConfig.staleMaxSec.toLong())
    var earliest: Long? = null
    for (entry in entries) {
        val valid = if (entry.latest.status == StopFeedStatus.API_ERROR) entry.lastValid else entry.latest
        if (valid == null) continue
        val staleAt = valid.fetchedAtMs + (freshMaxSec + 1L) * 1_000L
        val expiredAt = valid.fetchedAtMs + (staleMaxSec + 1L) * 1_000L
        val candidate = when {
            staleAt > nowMs -> staleAt
            expiredAt > nowMs -> expiredAt
            else -> null
        }
        if (candidate != null && (earliest == null || candidate < earliest)) {
            earliest = candidate
        }
    }
    return earliest
}

/**
 * Emite la hora actual al suscribirse y en los límites exactos de `STALE` y `EXPIRED` de las
 * entradas visibles, sin alterar ni cancelar la cadencia central de `Ticker`.
 */
@OptIn(ExperimentalCoroutinesApi::class)
internal fun freshnessWakeFlow(
    entries: Flow<Collection<StopFeeds>>,
    freshnessConfig: Flow<FreshnessConfig>,
    currentTimeMs: () -> Long,
): Flow<Long> = combine(entries, freshnessConfig) { list, cfg -> list to cfg }
    .distinctUntilChanged()
    .flatMapLatest { (list, cfg) ->
        flow {
            var now = currentTimeMs()
            emit(now)
            while (true) {
                val nextDeadline = nextFreshnessDeadlineMs(list, now, cfg) ?: break
                val waitMs = nextDeadline - currentTimeMs()
                if (waitMs > 0L) delay(waitMs)
                val after = currentTimeMs()
                now = maxOf(after, nextDeadline)
                emit(after)
            }
        }
    }
