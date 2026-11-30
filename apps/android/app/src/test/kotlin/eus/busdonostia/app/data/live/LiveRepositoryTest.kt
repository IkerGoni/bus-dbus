package eus.busdonostia.app.data.live

import eus.busdonostia.app.TestData
import eus.busdonostia.app.data.api.DbusClient
import eus.busdonostia.app.data.config.ApiConfig
import eus.busdonostia.app.data.db.LineColorEntity
import eus.busdonostia.app.domain.FreshnessConfig
import eus.busdonostia.app.domain.PollingConfig
import eus.busdonostia.app.domain.StopFeedStatus
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Puerta única a `tiemposParada` (H9): registra feeds, hora de la última respuesta real y colores. */
class LiveRepositoryTest {
    private val server = MockWebServer().apply { start() }

    @After
    fun tearDown() = server.shutdown()

    private var now = 1_700_000_000_000L
    private val liveFetches = mutableListOf<Long>()
    private val colors = mutableListOf<LineColorEntity>()

    private fun repo(scope: kotlinx.coroutines.CoroutineScope): LiveRepository {
        val cfg = ApiConfig.parse(TestData.bundledConfigJson)!!.copy(apiBaseUrl = server.url("/ws/").toString())
        return LiveRepository(
            client = DbusClient(OkHttpClient(), { cfg }, nowMs = { now }, warn = { _, _ -> }),
            language = { "es" },
            pollIntervalMs = { 30_000L },
            onLiveFetch = { liveFetches += it },
            onLineColors = { colors += it },
            scope = scope,
            nowMs = { now },
        )
    }

    @Test
    fun respuestaValidaQuedaRegistradaConHoraYColores() = runTest {
        server.enqueue(MockResponse().setBody(TestData.fixture("tiemposParada-1.json")))
        val live = repo(backgroundScope)
        val feed = live.fetchStop("1")
        assertEquals(StopFeedStatus.OK, feed.status)
        assertEquals(feed, live.feeds.value["1"]?.latest)
        assertEquals(listOf(now), liveFetches)
        testScheduler.advanceUntilIdle()
        assertTrue(colors.isNotEmpty())
    }

    @Test
    fun errorDeApiNoCuentaComoRespuestaRealYConservaLaValida() = runTest {
        server.enqueue(MockResponse().setBody(TestData.fixture("tiemposParada-1.json")))
        server.enqueue(MockResponse().setResponseCode(500))
        val live = repo(backgroundScope)
        val ok = live.fetchStop("1")
        now += 40_000
        assertEquals(StopFeedStatus.API_ERROR, live.fetchStop("1").status)
        assertEquals(ok, live.feeds.value["1"]?.lastValid)
        assertEquals(1, liveFetches.size)
    }

    @Test
    fun elSondeoReutilizaLoRecienteYPideLoViejo() = runTest {
        server.enqueue(MockResponse().setBody(TestData.fixture("tiemposParada-1.json")))
        server.enqueue(MockResponse().setBody(TestData.fixture("tiemposParada-1.json")))
        val live = repo(backgroundScope)
        val first = live.fetchStop("1") // p. ej. el motor
        now += 10_000
        assertEquals(first, live.pollStop("1"))
        assertEquals(1, server.requestCount)
        now += 15_000
        live.pollStop("1")
        assertEquals(2, server.requestCount)
        assertNull(live.feeds.value["2"])
    }

    @Test
    fun elSondeoNoReutilizaApiErrorYPermiteRecuperacionInmediata() = runTest {
        server.enqueue(MockResponse().setResponseCode(503))
        server.enqueue(MockResponse().setBody(TestData.fixture("tiemposParada-1.json")))
        val live = repo(backgroundScope)

        val failed = live.fetchStop("1")
        assertEquals(StopFeedStatus.API_ERROR, failed.status)
        assertEquals(1, server.requestCount)

        // 5 s después (< intervalo de 30 s), pollStop reintenta porque latest fue API_ERROR.
        now += 5_000
        val recovered = live.pollStop("1")
        assertEquals(StopFeedStatus.OK, recovered.status)
        assertEquals(2, server.requestCount)
        assertEquals(recovered, live.feeds.value["1"]?.latest)
        assertEquals(recovered, live.feeds.value["1"]?.lastValid)
    }

    @Test
    fun vacioRealYSinServicioReemplazanLlegadasAnterioresYSeReutilizanMientrasSonFrescos() = runTest {
        val emptyJson = """{"estado":"DATOS","parada":{"cod":"1","desc":"Boulevard 9"},"tiempos":[],"avisos":[]}"""
        server.enqueue(MockResponse().setBody(TestData.fixture("tiemposParada-1.json")))
        server.enqueue(MockResponse().setBody(emptyJson))
        server.enqueue(MockResponse().setResponseCode(500))
        server.enqueue(MockResponse().setBody(TestData.fixture("tiemposParada-1-sin-servicio.json")))
        server.enqueue(MockResponse().setResponseCode(500))
        val live = repo(backgroundScope)

        // 1. OK inicial
        assertEquals(StopFeedStatus.OK, live.fetchStop("1").status)
        // 2. Vacío real reemplaza a OK como lastValid y pollStop lo reutiliza si es reciente.
        now += 30_000
        val empty = live.fetchStop("1")
        assertEquals(StopFeedStatus.EMPTY, empty.status)
        now += 5_000
        assertEquals(empty, live.pollStop("1"))
        assertEquals(2, server.requestCount)
        // 3. Error posterior tras vacío real NO resucita el OK antiguo.
        now += 30_000
        assertEquals(StopFeedStatus.API_ERROR, live.fetchStop("1").status)
        assertEquals(empty, live.feeds.value["1"]?.lastValid)
        // 4. Sin servicio real reemplaza a vacío y sobrevive a un error posterior sin resucitar llegadas.
        now += 5_000
        val noService = live.pollStop("1")
        assertEquals(StopFeedStatus.NO_SERVICE, noService.status)
        now += 5_000
        assertEquals(noService, live.pollStop("1"))
        assertEquals(4, server.requestCount)
        now += 30_000
        assertEquals(StopFeedStatus.API_ERROR, live.fetchStop("1").status)
        assertEquals(noService, live.feeds.value["1"]?.lastValid)
        // 5. Historial acotado a liveFeedHistorySize (= 3 por defecto).
        assertEquals(3, live.feeds.value["1"]?.history?.size)
    }

    @Test
    fun elSondeoNoReutilizaFeedExpiradoAunqueLaVentanaDeIsFetchDueSeaMayor() = runTest {
        server.enqueue(MockResponse().setBody(TestData.fixture("tiemposParada-1.json")))
        server.enqueue(MockResponse().setBody(TestData.fixture("tiemposParada-1.json")))
        server.enqueue(MockResponse().setBody(TestData.fixture("tiemposParada-1.json")))
        var cfg = ApiConfig.parse(TestData.bundledConfigJson)!!.copy(
            apiBaseUrl = server.url("/ws/").toString(),
            polling = PollingConfig(foregroundVisibleSec = 120, fetchSlackSec = 5),
            freshness = FreshnessConfig(freshMaxSec = 10, staleMaxSec = 60),
        )
        val live = LiveRepository(
            client = DbusClient(OkHttpClient(), { cfg }, nowMs = { now }, warn = { _, _ -> }),
            language = { "es" },
            config = { cfg },
            onLiveFetch = { liveFetches += it },
            onLineColors = { colors += it },
            scope = backgroundScope,
            nowMs = { now },
        )

        val first = live.fetchStop("1")
        assertEquals(1, server.requestCount)

        // Ventana de isFetchDue = 120 - 5 = 115 s; con 50 s (STALE <= 60) sí se reutiliza.
        now += 50_000
        assertEquals(first, live.pollStop("1"))
        assertEquals(1, server.requestCount)

        // Caso obligatorio R2: fresh=10, stale=60, margen=5, intervalo=120, edad=75 (> 60 EXPIRED, < 115 y < 90 default).
        now += 25_000
        val refreshed = live.pollStop("1")
        assertEquals(2, server.requestCount)
        assertEquals(now, refreshed.fetchedAtMs)

        // Un cambio dinámico en el proveedor único de config activa surte efecto inmediato en pollStop.
        cfg = cfg.copy(freshness = FreshnessConfig(freshMaxSec = 10, staleMaxSec = 30))
        now += 35_000
        val refreshedAgain = live.pollStop("1")
        assertEquals(3, server.requestCount)
        assertEquals(now, refreshedAgain.fetchedAtMs)
    }
}
