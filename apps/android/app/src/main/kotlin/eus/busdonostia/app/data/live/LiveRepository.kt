package eus.busdonostia.app.data.live

import eus.busdonostia.app.data.api.DbusClient
import eus.busdonostia.app.data.db.LineColorEntity
import eus.busdonostia.app.data.db.lineColors
import eus.busdonostia.app.domain.FreshnessConfig
import eus.busdonostia.app.domain.FreshnessLevel
import eus.busdonostia.app.domain.PollingConfig
import eus.busdonostia.app.domain.StopFeed
import eus.busdonostia.app.domain.StopFeedStatus
import eus.busdonostia.app.domain.computeFreshness
import eus.busdonostia.app.domain.reusableFeed
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/**
 * Única puerta a `tiemposParada` de la app, la pida la UI o el motor (H9). Guarda cada
 * resultado en [feeds], avisa de la hora de la última respuesta real (A07) y de los
 * colores de línea vistos en vivo. Una sola petición por parada a la vez (H16).
 */
class LiveRepository(
    private val client: DbusClient,
    /** `es` | `eu`: el idioma de la app. */
    private val language: () -> String,
    /** `foregroundVisibleSec` de la config, en ms. */
    private val pollIntervalMs: () -> Long,
    private val onLiveFetch: (fetchedAtMs: Long) -> Unit,
    private val onLineColors: suspend (List<LineColorEntity>) -> Unit,
    private val scope: CoroutineScope,
    private val nowMs: () -> Long = System::currentTimeMillis,
    historySize: () -> Int = { FreshnessConfig().liveFeedHistorySize },
    private val pollingConfig: () -> PollingConfig = { PollingConfig() },
    private val freshnessConfig: () -> FreshnessConfig = { FreshnessConfig() },
) {
    private val live = LiveFeeds(historySize)
    private val inFlight = InFlight<String, StopFeed>(scope)

    /** Respuestas de esta sesión por parada (A01, A04, A06, badge y motor). */
    val feeds: StateFlow<Map<String, StopFeeds>> = live.feeds

    suspend fun fetchStop(stopId: String): StopFeed = inFlight.run(stopId) {
        val feed = client.tiemposParada(stopId, language())
        live.record(stopId, feed)
        if (feed.status != StopFeedStatus.API_ERROR) onLiveFetch(feed.fetchedAtMs)
        if (feed.status == StopFeedStatus.OK) scope.launch { onLineColors(feed.lineColors()) }
        feed
    }

    /**
     * Sondeo periódico de la UI: si alguien (el motor u otra pantalla) obtuvo una respuesta
     * válida y no expirada hace menos de un intervalo (− `fetchSlackSec` de margen), la reutiliza
     * en vez de pedir otra (H16). Un `API_ERROR` o un feed `EXPIRED` nunca se reutilizan, aunque
     * la ventana de `isFetchDue` sea mayor que `staleMaxSec`.
     */
    suspend fun pollStop(
        stopId: String,
        freshness: FreshnessConfig = freshnessConfig(),
    ): StopFeed {
        val now = nowMs()
        val candidate = feeds.value[stopId]?.latest?.takeIf {
            it.status != StopFeedStatus.API_ERROR &&
                computeFreshness(it.fetchedAtMs, now, freshness) != FreshnessLevel.EXPIRED
        }
        return reusableFeed(
            known = candidate,
            nowMs = now,
            intervalMs = pollIntervalMs(),
            config = pollingConfig(),
        ) ?: fetchStop(stopId)
    }

    /** Consulta todas las [stops] en paralelo (una petición por parada, como el bot). */
    suspend fun fetchStops(stops: Set<String>) = coroutineScope {
        stops.map { async { fetchStop(it) } }.awaitAll()
    }
}
