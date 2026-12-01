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
import eus.busdonostia.app.domain.PollingConfig
import eus.busdonostia.app.domain.StopFeed
import eus.busdonostia.app.domain.StopFeedStatus
import eus.busdonostia.app.domain.Ticker
import eus.busdonostia.app.domain.nearbyStops
import eus.busdonostia.app.domain.nextAlertSource
import eus.busdonostia.app.ui.home.HomeViewModel
import eus.busdonostia.app.ui.home.homeUiState
import eus.busdonostia.app.ui.stopdetail.StopDetailUiState
import eus.busdonostia.app.ui.stopdetail.StopDetailViewModel
import eus.busdonostia.app.ui.stopdetail.stopDetailUiState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
@OptIn(ExperimentalCoroutinesApi::class)
class HomeStopDetailFreshnessTest {
    private val server = MockWebServer().apply { start() }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
        server.shutdown()
    }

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
    fun inicioSugiereLaParadaMasCercanaDelCatalogoRealDesdeLaConfig() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val cfg = MutableStateFlow(ApiConfig.parse(TestData.bundledConfigJson)!!)
        val vm = HomeViewModel(
            catalog = MutableStateFlow(catalogReady),
            favorites = MutableStateFlow(emptyList()),
            alerts = MutableStateFlow(emptyList()),
            feeds = MutableStateFlow(emptyMap()),
            ticker = Ticker(backgroundScope, nowMs = { t0 }),
            config = cfg,
            pollWatched = {},
            fetchStops = {},
            pauseAlert = {},
            undoPauseAlert = {},
            toggleFavorite = { _, _, _, _ -> },
            appScope = backgroundScope,
            // Gros (Donostia): dentro de la red; el catálogo real trae coordenadas para las paradas cercanas.
            locate = { 43.3183 to -1.9818 },
        )
        // El límite lo fija la config, no un literal: 1 y luego 2 deben ser aceptados por validate().
        val expectedOne = nearbyStops(catalog, 43.3183, -1.9818, cfg.value.uiLimits.homeNearbyStopsLimit, cfg.value.geo)
        assertEquals(1, cfg.value.uiLimits.homeNearbyStopsLimit)
        assertEquals(1, expectedOne.size)

        assertEquals(expectedOne.single().stop.cod, vm.closestStop()?.cod)

        cfg.value = cfg.value.copy(uiLimits = cfg.value.uiLimits.copy(homeNearbyStopsLimit = 2))
        assertTrue(cfg.value.validate().isEmpty())
        // closestStop() sugiere una sola tarjeta; con límite 2 la primera sigue siendo la más cercana.
        assertEquals(expectedOne.single().stop.cod, vm.closestStop()?.cod)
    }

    @Test
    fun inicioEligeElAvisoQueSonaraAntesAunqueSuBusLlegueDespues() {
        val firstBus = alert340.single().copy(minutesAhead = 1)
        val firstAlert = firstBus.copy(id = "a2", lineId = "28", minutesAhead = 15)
        val live = LiveFeeds()
        live.record("340", StopFeed(
            status = StopFeedStatus.OK,
            arrivals = listOf(
                Arrival("35", "35", "Ospitaleak", 10, null, ArrivalSource.LIVE, t0, null),
                Arrival("28", "32", "Ospitaleak", 18, null, ArrivalSource.LIVE, t0, null),
            ),
            notice = null, fetchedAtMs = t0, stopName = firstBus.stopName,
        ))
        val state = homeUiState(catalogReady, emptyList(), listOf(firstBus, firstAlert), live.feeds.value, t0)
        assertEquals(firstAlert.id, state.nextAlert?.rule?.id)
    }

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

    @Test
    fun detalleEInicioNoMuestranExpiradosDesdeTickRetenidoSinSuscriptores() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        var clockMs = t0
        val ticker = Ticker(backgroundScope, nowMs = { clockMs })
        val cfg = MutableStateFlow(ApiConfig.parse(TestData.bundledConfigJson)!!)
        val live = LiveFeeds()
        live.record(
            "340",
            StopFeed(
                status = StopFeedStatus.OK,
                arrivals = listOf(Arrival("35", "35", "Ospitaleak", 6, "08:06", ArrivalSource.LIVE, t0, null)),
                notice = null,
                fetchedAtMs = t0,
                stopName = "Pío Baroja 10",
            ),
        )

        // Sin suscriptores, ticker.now.value queda retenido en t0 aunque el reloj real avanza 100 s (EXPIRED).
        assertEquals(t0, ticker.now.value)
        clockMs = t0 + 100_000L
        assertEquals(t0, ticker.now.value)

        val detailVm = StopDetailViewModel(
            stopId = "340",
            highlightLine = null,
            catalog = MutableStateFlow(catalogReady),
            feeds = live.feeds,
            ticker = ticker,
            config = cfg,
            favorites = MutableStateFlow(fav340),
            pollStop = { error("no network") },
            fetchStop = { error("no network") },
            recordRecentStop = { _, _, _ -> },
            toggleFavorite = { _, _, _, _ -> },
            appScope = backgroundScope,
        )
        val homeVm = HomeViewModel(
            catalog = MutableStateFlow(catalogReady),
            favorites = MutableStateFlow(fav340),
            alerts = MutableStateFlow(alert340),
            feeds = live.feeds,
            ticker = ticker,
            config = cfg,
            pollWatched = {},
            fetchStops = {},
            pauseAlert = {},
            undoPauseAlert = {},
            toggleFavorite = { _, _, _, _ -> },
            appScope = backgroundScope,
        )

        // Estado inicial inmediato (frame 0): Error, nunca Live con datos expirados.
        assertEquals(ArrivalsView.Error, detailVm.state.value.view)
        assertTrue(detailVm.state.value.rows.isEmpty())
        assertEquals(ArrivalsView.Error, homeVm.state.value.favorites.single().view)
        assertEquals(ComputedAlertStatus.ACTIVE, homeVm.state.value.nextAlert!!.status)
        assertNull(homeVm.state.value.nextAlert!!.nextArrival)

        // Al suscribirse (lifecycle real): ninguna emisión presenta Live ni STALE por el replay de ticker.now.value.
        val detailSeen = mutableListOf<StopDetailUiState>()
        val homeViewsSeen = mutableListOf<ArrivalsView>()
        val detailJob = backgroundScope.launch { detailVm.state.collect { detailSeen += it } }
        val homeJob = backgroundScope.launch { homeVm.state.collect { homeViewsSeen += it.favorites.single().view } }
        runCurrent()

        assertTrue(detailSeen.isNotEmpty())
        assertTrue(detailSeen.all { it.view == ArrivalsView.Error && it.rows.isEmpty() })
        assertTrue(homeViewsSeen.isNotEmpty())
        assertTrue(homeViewsSeen.all { it == ArrivalsView.Error })
        assertEquals(ComputedAlertStatus.ACTIVE, homeVm.state.value.nextAlert!!.status)
        assertNull(homeVm.state.value.nextAlert!!.nextArrival)

        detailJob.cancel()
        homeJob.cancel()
    }

    @Test
    fun detalleEvaluaExpiracionEnVisibleSinCancelarCadenciaCentralDelTicker() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val ticker = Ticker(backgroundScope, nowMs = { t0 + testScheduler.currentTime })
        val cfg = MutableStateFlow(ApiConfig.parse(TestData.bundledConfigJson)!!)
        val live = LiveFeeds()
        live.record("340", parseStopFeed(TestData.fixture("tiemposParada-340-datos-avisos.json"), t0))

        val detailVm = StopDetailViewModel(
            stopId = "340",
            highlightLine = null,
            catalog = MutableStateFlow(catalogReady),
            feeds = live.feeds,
            ticker = ticker,
            config = cfg,
            favorites = MutableStateFlow(fav340),
            pollStop = { error("no network") },
            fetchStop = { error("no network") },
            recordRecentStop = { _, _, _ -> },
            toggleFavorite = { _, _, _, _ -> },
            appScope = backgroundScope,
        )

        val centralTicks = mutableListOf<Long>()
        val tickJob = backgroundScope.launch { ticker.now.collect { centralTicks += it } }
        val stateJob = backgroundScope.launch { detailVm.state.collect {} }
        runCurrent()

        assertTrue(detailVm.state.value.view is ArrivalsView.Live)
        assertEquals(listOf(t0), centralTicks)

        // 30 s: cadencia central del Ticker sigue a 30 s; el dato aún es FRESH.
        advanceTimeBy(30_000)
        runCurrent()
        assertTrue(detailVm.state.value.view is ArrivalsView.Live)
        assertEquals(listOf(t0, t0 + 30_000), centralTicks)

        // 46 s: transición exacta a STALE mientras sigue visible.
        advanceTimeBy(16_000)
        runCurrent()
        assertEquals(DegradedReason.STALE, (detailVm.state.value.view as ArrivalsView.Degraded).reason)

        // 90 s: el Ticker central late a 60 s y 90 s; en 90 s todavía es STALE.
        advanceTimeBy(44_000)
        runCurrent()
        assertEquals(DegradedReason.STALE, (detailVm.state.value.view as ArrivalsView.Degraded).reason)
        assertEquals(listOf(t0, t0 + 30_000, t0 + 60_000, t0 + 90_000), centralTicks)

        // 91 s: expira a Error en visible SIN esperar al siguiente tick central de 120 s.
        advanceTimeBy(1_000)
        runCurrent()
        assertEquals(ArrivalsView.Error, detailVm.state.value.view)
        assertTrue(detailVm.state.value.rows.isEmpty())

        // 120 s: la cadencia central de Ticker NO se canceló y sigue latiendo cada 30 s.
        advanceTimeBy(29_000)
        runCurrent()
        assertEquals(
            listOf(t0, t0 + 30_000, t0 + 60_000, t0 + 90_000, t0 + 120_000),
            centralTicks,
        )
        assertEquals(ArrivalsView.Error, detailVm.state.value.view)

        stateJob.cancel()
        tickJob.cancel()
    }

    @Test
    fun lifecycleRealInicioYDetalleCompartenFeedYNoReutilizanExpiradoConIntervaloLargo() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            var clockMs = t0
            val now = { clockMs }
            val ticker = Ticker(backgroundScope, nowMs = now)
            val longPollingCfg = ApiConfig.parse(TestData.bundledConfigJson)!!.copy(
                apiBaseUrl = server.url("/ws/").toString(),
                polling = PollingConfig(foregroundVisibleSec = 120, fetchSlackSec = 5),
                freshness = FreshnessConfig(freshMaxSec = 10, staleMaxSec = 60),
            )
            val cfgFlow = MutableStateFlow(longPollingCfg)
            val repo = LiveRepository(
                client = DbusClient(OkHttpClient(), { cfgFlow.value }, nowMs = now, warn = { _, _ -> }),
                language = { "es" },
                config = { cfgFlow.value },
                onLiveFetch = {},
                scope = ioScope,
                nowMs = now,
            )

            server.enqueue(MockResponse().setBody(TestData.fixture("tiemposParada-340-datos-avisos.json")))
            server.enqueue(MockResponse().setBody(TestData.fixture("tiemposParada-340-datos-avisos.json")))

            val homeVm = HomeViewModel(
                catalog = MutableStateFlow(catalogReady),
                favorites = MutableStateFlow(fav340),
                alerts = MutableStateFlow(alert340),
                feeds = repo.feeds,
                ticker = ticker,
                config = cfgFlow,
                pollWatched = {},
                fetchStops = { stops -> repo.fetchStops(stops) },
                pauseAlert = {},
                undoPauseAlert = {},
                toggleFavorite = { _, _, _, _ -> },
                appScope = backgroundScope,
            )

            // 1. Inicio consulta la parada 340.
            repo.pollStop("340")
            assertEquals(1, server.requestCount)

            // 2. Detalle abre 10 s después: arranca Live desde el feed compartido y pollWhileVisible no duplica HTTP.
            clockMs = t0 + 10_000L
            val detailVm = StopDetailViewModel(
                stopId = "340",
                highlightLine = null,
                catalog = MutableStateFlow(catalogReady),
                feeds = repo.feeds,
                ticker = ticker,
                config = cfgFlow,
                favorites = MutableStateFlow(fav340),
                pollStop = repo::pollStop,
                fetchStop = repo::fetchStop,
                recordRecentStop = { _, _, _ -> },
                toggleFavorite = { _, _, _, _ -> },
                appScope = backgroundScope,
            )
            assertTrue(detailVm.state.value.view is ArrivalsView.Live)

            val homeJob = backgroundScope.launch { homeVm.state.collect {} }
            val detailJob = backgroundScope.launch { detailVm.state.collect {} }
            val pollJob = ioScope.launch { detailVm.pollWhileVisible() }
            runCurrent()
            assertEquals(1, server.requestCount)

            // 3. Pasa a segundo plano (sin suscriptores) y el dato caduca a los 75 s (> 60 stale, < 115 isFetchDue, < 90 default).
            pollJob.cancel()
            detailJob.cancel()
            homeJob.cancel()
            runCurrent()
            clockMs = t0 + 75_000L

            // 4. Vuelve a visible: ambos ven Error inmediatamente (sin flash Live) y pollWhileVisible pide dato nuevo.
            val detailSeenAfterResume = mutableListOf<ArrivalsView>()
            val detailResumeJob = backgroundScope.launch { detailVm.state.collect { detailSeenAfterResume += it.view } }
            val homeResumeJob = backgroundScope.launch { homeVm.state.collect {} }
            runCurrent()
            assertFalse(detailSeenAfterResume.any { it is ArrivalsView.Live || it is ArrivalsView.Degraded })
            assertEquals(ArrivalsView.Error, detailVm.state.value.view)
            assertEquals(ArrivalsView.Error, homeVm.state.value.favorites.single().view)
            assertNull(homeVm.state.value.nextAlert!!.nextArrival)

            val resumePollJob = ioScope.launch { detailVm.pollWhileVisible() }
            withContext(Dispatchers.Default) {
                withTimeout(5_000L) {
                    repo.feeds.first { it["340"]?.latest?.fetchedAtMs == t0 + 75_000L }
                }
            }
            resumePollJob.cancel()
            runCurrent()
            assertEquals(2, server.requestCount)
            assertTrue(detailVm.state.value.view is ArrivalsView.Live)
            assertTrue(homeVm.state.value.favorites.single().view is ArrivalsView.Live)

            detailResumeJob.cancel()
            homeResumeJob.cancel()
        } finally {
            ioScope.cancel()
        }
    }
}
