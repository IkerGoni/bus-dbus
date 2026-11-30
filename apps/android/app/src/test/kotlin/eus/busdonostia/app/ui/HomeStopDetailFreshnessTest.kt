package eus.busdonostia.app.ui

import eus.busdonostia.app.TestData
import eus.busdonostia.app.data.api.DbusClient
import eus.busdonostia.app.data.api.parseStopFeed
import eus.busdonostia.app.data.config.ApiConfig
import eus.busdonostia.app.data.live.LiveFeeds
import eus.busdonostia.app.data.live.LiveRepository
import eus.busdonostia.app.domain.AlertRule
import eus.busdonostia.app.domain.Arrival
import eus.busdonostia.app.domain.ArrivalSource
import eus.busdonostia.app.domain.ArrivalsView
import eus.busdonostia.app.domain.ComputedAlertStatus
import eus.busdonostia.app.domain.DegradedReason
import eus.busdonostia.app.domain.Favorite
import eus.busdonostia.app.domain.FavoriteType
import eus.busdonostia.app.domain.FreshnessConfig
import eus.busdonostia.app.domain.NextAlertSource
import eus.busdonostia.app.domain.StopFeed
import eus.busdonostia.app.domain.StopFeedStatus
import eus.busdonostia.app.domain.nextAlertSource
import eus.busdonostia.app.ui.home.homeUiState
import eus.busdonostia.app.ui.stopdetail.stopDetailUiState
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Contrato compartido de feed vivo y frescura entre Inicio (A01), Detalle (A05) y avisos:
 * - Inicio y Detalle leen el mismo `LiveRepository.feeds` (sin estado paralelo ni parpadeo `Loading`).
 * - `FRESH → STALE → EXPIRED` se aplica igual aunque no haya `API_ERROR`.
 * - Los datos expirados nunca alimentan filas ni disparan avisos.
 */
class HomeStopDetailFreshnessTest {
    private val server = MockWebServer().apply { start() }

    @After
    fun tearDown() = server.shutdown()

    private val catalog = TestData.catalog
    private val catalogReady = Result.success(catalog)
    private val t0 = 1_700_000_000_000L
    private val fav340 = listOf(Favorite(FavoriteType.STOP, "340", null, 1L))
    private val alert340 = listOf(
        AlertRule(
            id = "a1",
            stopId = "340",
            stopName = "Pío Baroja 10",
            lineId = "35",
            minutesAhead = 10,
            createdAtMs = t0 - 1_000L,
        ),
    )

    @Test
    fun inicioYDetalleCompartenFeedYExpiranSinFalloSinAlimentarAvisos() {
        val live = LiveFeeds()
        val ok = StopFeed(
            status = StopFeedStatus.OK,
            arrivals = listOf(Arrival("35", "35", "Ospitaleak", 6, "08:06", ArrivalSource.LIVE, t0, null)),
            notice = null,
            fetchedAtMs = t0,
            stopName = "Pío Baroja 10",
        )
        live.record("340", ok)

        fun buildPair(nowMs: Long, cfg: FreshnessConfig = FreshnessConfig()) =
            homeUiState(catalogReady, fav340, alert340, live.feeds.value, nowMs, freshnessConfig = cfg) to
                stopDetailUiState("340", catalogReady, live.feeds.value["340"], nowMs, freshnessConfig = cfg, favorites = fav340)

        // 1. FRESH (45_999 ms): ambos ven Live, mismas filas y el aviso dispara.
        val (homeFresh, detailFresh) = buildPair(t0 + 45_999)
        assertTrue(homeFresh.favorites.single().view is ArrivalsView.Live)
        assertTrue(detailFresh.view is ArrivalsView.Live)
        assertEquals(homeFresh.favorites.single().view, detailFresh.view)
        assertEquals(1, detailFresh.rows.size)
        assertEquals(ComputedAlertStatus.TRIGGERED, homeFresh.nextAlert!!.status)
        assertNotNull(homeFresh.nextAlert!!.nextArrival)

        // 2. STALE (46_000 ms y 90_999 ms): ambos degradan a STALE, aún utilizable.
        val (homeStaleStart, detailStaleStart) = buildPair(t0 + 46_000)
        assertEquals(DegradedReason.STALE, (homeStaleStart.favorites.single().view as ArrivalsView.Degraded).reason)
        assertEquals(DegradedReason.STALE, (detailStaleStart.view as ArrivalsView.Degraded).reason)
        assertEquals(ComputedAlertStatus.TRIGGERED, homeStaleStart.nextAlert!!.status)

        val (homeStaleEnd, detailStaleEnd) = buildPair(t0 + 90_999)
        assertEquals(DegradedReason.STALE, (homeStaleEnd.favorites.single().view as ArrivalsView.Degraded).reason)
        assertEquals(DegradedReason.STALE, (detailStaleEnd.view as ArrivalsView.Degraded).reason)

        // 3. EXPIRED (91_000 ms) SIN ningún API_ERROR: ambos pasan a Error, filas vacías y el aviso NO usa datos caducados.
        val (homeExpired, detailExpired) = buildPair(t0 + 91_000)
        assertEquals(ArrivalsView.Error, homeExpired.favorites.single().view)
        assertTrue(homeExpired.favorites.single().arrivals.isEmpty())
        assertTrue(homeExpired.favorites.single().rows.isEmpty())
        assertEquals(ArrivalsView.Error, detailExpired.view)
        assertTrue(detailExpired.rows.isEmpty())
        assertEquals(ArrivalsView.Error, homeExpired.nextAlertView)
        assertEquals(ComputedAlertStatus.ACTIVE, homeExpired.nextAlert!!.status)
        assertNull(homeExpired.nextAlert!!.nextArrival)
        assertNull(homeExpired.nextAlert!!.remainingMin)
        assertEquals(NextAlertSource.FeedError, nextAlertSource(homeExpired.nextAlert!!, homeExpired.nextAlertView))
    }

    @Test
    fun vacioRealSinServicioErrorPosteriorYRecuperacionSincronizadosEntreInicioYDetalle() {
        val live = LiveFeeds()
        val noService = parseStopFeed(TestData.fixture("tiemposParada-1-sin-servicio.json"), t0)
        live.record("340", noService)

        // Sin servicio real: ambos lo muestran y el aviso no dispara.
        val homeNoService = homeUiState(catalogReady, fav340, alert340, live.feeds.value, t0 + 10_000)
        val detailNoService = stopDetailUiState("340", catalogReady, live.feeds.value["340"], t0 + 10_000, favorites = fav340)
        assertEquals(DegradedReason.NO_SERVICE, (homeNoService.favorites.single().view as ArrivalsView.Degraded).reason)
        assertEquals(DegradedReason.NO_SERVICE, (detailNoService.view as ArrivalsView.Degraded).reason)
        assertEquals(NextAlertSource.NoService, nextAlertSource(homeNoService.nextAlert!!, homeNoService.nextAlertView))

        // Error posterior: conserva NO_SERVICE mientras no caduque y pasa a Error al expirar.
        live.record("340", StopFeed(StopFeedStatus.API_ERROR, emptyList(), null, t0 + 30_000))
        val detailAfterErrStale = stopDetailUiState("340", catalogReady, live.feeds.value["340"], t0 + 60_000, favorites = fav340)
        assertEquals(DegradedReason.NO_SERVICE, (detailAfterErrStale.view as ArrivalsView.Degraded).reason)
        val homeAfterErrExpired = homeUiState(catalogReady, fav340, alert340, live.feeds.value, t0 + 91_000)
        val detailAfterErrExpired = stopDetailUiState("340", catalogReady, live.feeds.value["340"], t0 + 91_000, favorites = fav340)
        assertEquals(ArrivalsView.Error, homeAfterErrExpired.favorites.single().view)
        assertEquals(ArrivalsView.Error, detailAfterErrExpired.view)

        // Recuperación con un feed OK fresco: ambos vuelven a Live a la vez.
        val recovered = parseStopFeed(TestData.fixture("tiemposParada-340-datos-avisos.json"), t0 + 100_000)
        live.record("340", recovered)
        val homeRecovered = homeUiState(catalogReady, fav340, alert340, live.feeds.value, t0 + 100_000)
        val detailRecovered = stopDetailUiState("340", catalogReady, live.feeds.value["340"], t0 + 100_000, favorites = fav340)
        assertTrue(homeRecovered.favorites.single().view is ArrivalsView.Live)
        assertTrue(detailRecovered.view is ArrivalsView.Live)
        assertEquals(recovered.arrivals.size, detailRecovered.rows.size)
        assertEquals(ComputedAlertStatus.TRIGGERED, homeRecovered.nextAlert!!.status)
    }

    @Test
    fun liveRepositoryCompartidoReutilizaEntreInicioYDetalleYRecuperaTrasError() = runTest {
        var now = t0
        val cfg = ApiConfig.parse(TestData.bundledConfigJson)!!.copy(apiBaseUrl = server.url("/ws/").toString())
        val repo = LiveRepository(
            client = DbusClient(OkHttpClient(), { cfg }, nowMs = { now }, warn = { _, _ -> }),
            language = { "es" },
            pollIntervalMs = { 30_000L },
            onLiveFetch = {},
            onLineColors = {},
            scope = backgroundScope,
            nowMs = { now },
        )

        server.enqueue(MockResponse().setBody(TestData.fixture("tiemposParada-340-datos-avisos.json")))
        server.enqueue(MockResponse().setResponseCode(500))
        server.enqueue(MockResponse().setBody(TestData.fixture("tiemposParada-340-datos-avisos.json")))

        // Inicio consulta la parada 340.
        repo.pollStop("340")
        assertEquals(1, server.requestCount)

        // Detalle abre 10 s después: estado inicial ya Live sin repetir HTTP.
        now += 10_000
        val detailInitial = stopDetailUiState("340", catalogReady, repo.feeds.value["340"], now, favorites = fav340)
        assertTrue(detailInitial.view is ArrivalsView.Live)
        repo.pollStop("340")
        assertEquals(1, server.requestCount)

        // A los 91 s (sin refresco previo): ambos ven Error.
        now = t0 + 91_000
        assertEquals(ArrivalsView.Error, homeUiState(catalogReady, fav340, alert340, repo.feeds.value, now).favorites.single().view)
        assertEquals(ArrivalsView.Error, stopDetailUiState("340", catalogReady, repo.feeds.value["340"], now, favorites = fav340).view)

        // Intento fallido (500) y recuperación inmediata al siguiente pollStop (no reutiliza API_ERROR).
        repo.pollStop("340")
        assertEquals(2, server.requestCount)
        assertEquals(ArrivalsView.Error, stopDetailUiState("340", catalogReady, repo.feeds.value["340"], now, favorites = fav340).view)

        now += 5_000
        repo.pollStop("340")
        assertEquals(3, server.requestCount)
        assertTrue(homeUiState(catalogReady, fav340, alert340, repo.feeds.value, now).favorites.single().view is ArrivalsView.Live)
        assertTrue(stopDetailUiState("340", catalogReady, repo.feeds.value["340"], now, favorites = fav340).view is ArrivalsView.Live)
    }
}
