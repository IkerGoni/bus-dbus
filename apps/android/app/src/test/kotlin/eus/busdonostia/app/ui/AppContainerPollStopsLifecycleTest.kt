package eus.busdonostia.app.ui

import android.app.Application
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import eus.busdonostia.app.AppContainer
import eus.busdonostia.app.TestData
import eus.busdonostia.app.data.config.ApiConfig
import eus.busdonostia.app.data.config.ConfigSource
import eus.busdonostia.app.data.db.toEntity
import eus.busdonostia.app.domain.ArrivalsView
import eus.busdonostia.app.domain.Favorite
import eus.busdonostia.app.domain.FavoriteType
import eus.busdonostia.app.domain.FreshnessConfig
import eus.busdonostia.app.domain.PollingConfig
import eus.busdonostia.app.ui.alerts.pollStops
import eus.busdonostia.app.ui.home.HomeViewModel
import eus.busdonostia.app.ui.stopdetail.StopDetailViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

/**
 * Regresión R2 de cableado real (`AppContainer` + `AlertsShared.pollStops` + `HomeViewModel` +
 * `StopDetailViewModel`) y reanudación con un [LifecycleOwner] real (`LifecycleRegistry` +
 * `repeatOnLifecycle(STARTED)`), sin editar `AlertsShared` ni composables.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class AppContainerPollStopsLifecycleTest {
    private val t0 = 1_700_000_000_000L
    private lateinit var mainDispatcher: kotlinx.coroutines.ExecutorCoroutineDispatcher

    @Before
    fun setUp() {
        mainDispatcher = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
        Dispatchers.setMain(mainDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
        mainDispatcher.close()
    }

    private class TestLifecycleOwner : LifecycleOwner {
        val registry = LifecycleRegistry.createUnsafe(this)
        override val lifecycle: Lifecycle get() = registry
    }

    private fun activeConfigR2(): ApiConfig = ApiConfig.parse(TestData.bundledConfigJson)!!.copy(
        polling = PollingConfig(foregroundVisibleSec = 120, fetchSlackSec = 5),
        freshness = FreshnessConfig(freshMaxSec = 10, staleMaxSec = 60),
    )

    private fun stubbedHttp(
        body: String,
        requests: AtomicInteger,
        secondRequestStarted: CountDownLatch? = null,
        releaseSecondRequest: CountDownLatch? = null,
    ): OkHttpClient = OkHttpClient.Builder()
        .addInterceptor { chain ->
            val n = requests.incrementAndGet()
            if (n == 2) {
                secondRequestStarted?.countDown()
                releaseSecondRequest?.await(5, TimeUnit.SECONDS)
            }
            Response.Builder()
                .request(chain.request())
                .protocol(Protocol.HTTP_1_1)
                .code(200)
                .message("OK")
                .body(body.toResponseBody("application/json".toMediaType()))
                .build()
        }
        .build()

    private suspend fun setupContainer(
        http: OkHttpClient,
        nowMs: () -> Long,
    ): AppContainer {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val container = AppContainer(app, httpClient = http, nowMs = nowMs)
        // Esperar a que `AppContainer.init` y `SettingsStore.init` terminen su carga inicial en IO.
        withTimeout(5_000L) {
            container.configRepository.configSource.first { it != ConfigSource.DEFAULTS }
            container.catalog.first { it != null }
            container.settings.ready.first { it }
        }
        val r2Cfg = activeConfigR2()
        assertEquals(emptyList<String>(), r2Cfg.validate())
        container.configRepository.initializeFromDisk { r2Cfg }
        assertEquals(r2Cfg, container.configRepository.config.value)
        return container
    }

    @Test
    fun pollStopsUsaConfigActivaYNoConservaFeedCaducadoEnCasoR2() = runBlocking {
        val clockMs = AtomicReference(t0)
        val requests = AtomicInteger(0)
        val container = setupContainer(
            http = stubbedHttp(TestData.fixture("tiemposParada-340-datos-avisos.json"), requests),
            nowMs = { clockMs.get() },
        )
        try {
            // 1. Primera consulta vía AppContainer.pollStops (misma ruta que Inicio).
            val firstPoll = launch(Dispatchers.Default) { container.pollStops(flowOf(setOf("340"))) }
            withTimeout(5_000L) {
                container.live.feeds.first { it["340"]?.latest?.fetchedAtMs == t0 }
                container.settings.lastLiveFetchMs.first { it == t0 }
            }
            firstPoll.cancel()
            assertEquals(1, requests.get())

            // 2. Edad 50 s (STALE <= 60 y < 120 - 5): pollStops reutiliza el feed vigente.
            clockMs.set(t0 + 50_000L)
            val stalePoll = launch(Dispatchers.Default) { container.pollStops(flowOf(setOf("340"))) }
            withTimeout(5_000L) {
                assertEquals(t0, container.live.pollStop("340").fetchedAtMs)
            }
            stalePoll.cancel()
            assertEquals(1, requests.get())

            // 3. Caso obligatorio R2: fresh=10, stale=60, margen=5, intervalo=120, edad=75 (> 60 EXPIRED, < 115 y < 90 default).
            clockMs.set(t0 + 75_000L)
            val expiredPoll = launch(Dispatchers.Default) { container.pollStops(flowOf(setOf("340"))) }
            withTimeout(5_000L) {
                container.live.feeds.first { it["340"]?.latest?.fetchedAtMs == t0 + 75_000L }
            }
            expiredPoll.cancel()
            assertEquals(2, requests.get())
        } finally {
            container.appScope.coroutineContext.job.cancelAndJoin()
            container.database.close()
        }
    }

    @Test
    fun reanudacionConLifecycleOwnerRealRefrescaInicioYDetalleSinMostrarExpirados() = runBlocking {
        val clockMs = AtomicReference(t0)
        val requests = AtomicInteger(0)
        val secondRequestStarted = CountDownLatch(1)
        val releaseSecondRequest = CountDownLatch(1)
        val container = setupContainer(
            http = stubbedHttp(
                body = TestData.fixture("tiemposParada-340-datos-avisos.json"),
                requests = requests,
                secondRequestStarted = secondRequestStarted,
                releaseSecondRequest = releaseSecondRequest,
            ),
            nowMs = { clockMs.get() },
        )
        val viewModelJobs = mutableListOf<Job>()
        try {
            // Favorita en parada 340 para que HomeViewModel.pollWhileVisible() pase por AppContainer.pollStops(watched).
            container.database.favorites().insert(Favorite(FavoriteType.STOP, "340", null, t0).toEntity())
            withTimeout(5_000L) {
                container.favorites.first { list -> list.any { it.stopId == "340" } }
            }

            val homeVm = HomeViewModel(container)
                .also { viewModelJobs += it.viewModelScope.coroutineContext.job }
            val detailVm = StopDetailViewModel(container, "340", null)
                .also { viewModelJobs += it.viewModelScope.coroutineContext.job }
            val owner = TestLifecycleOwner()
            owner.registry.currentState = Lifecycle.State.CREATED

            val homeViewsOnResume = Collections.synchronizedList(mutableListOf<ArrivalsView>())
            val detailViewsOnResume = Collections.synchronizedList(mutableListOf<ArrivalsView>())
            val recordingResume = AtomicBoolean(false)

            // Mismo patrón real de HomeScreen y StopDetailScreen: repeatOnLifecycle(STARTED).
            val homePollJob = launch(Dispatchers.Main) {
                owner.repeatOnLifecycle(Lifecycle.State.STARTED) { homeVm.pollWhileVisible("340") }
            }
            val homeStateJob = launch(Dispatchers.Main) {
                owner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                    homeVm.state.collect { st ->
                        if (recordingResume.get()) st.favorites.firstOrNull()?.view?.let { homeViewsOnResume += it }
                    }
                }
            }
            val detailStateJob = launch(Dispatchers.Main) {
                owner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                    detailVm.state.collect { st ->
                        if (recordingResume.get()) detailViewsOnResume += st.view
                    }
                }
            }

            // 1. Visible (STARTED en t0): Inicio consulta vía pollStops y tanto Inicio como Detalle ven Live.
            withContext(Dispatchers.Main) { owner.registry.currentState = Lifecycle.State.STARTED }
            withTimeout(5_000L) {
                homeVm.state.first { it.favorites.singleOrNull()?.view is ArrivalsView.Live }
                detailVm.state.first { it.view is ArrivalsView.Live }
                container.settings.lastLiveFetchMs.first { it == t0 }
            }
            assertEquals(1, requests.get())

            // 2. Segundo plano (STARTED -> CREATED) y el dato envejece 75 s (> staleMaxSec=60, < 120-5=115, < 90 default).
            withContext(Dispatchers.Main) { owner.registry.currentState = Lifecycle.State.CREATED }
            withTimeout(5_000L) {
                // Esperar a que las suscripciones de repeatOnLifecycle(STARTED) queden detenidas y limpiadas.
                while (homeVm.state.value.favorites.isNotEmpty() || detailVm.state.value.view != ArrivalsView.Loading) {
                    kotlinx.coroutines.yield()
                }
            }
            clockMs.set(t0 + 75_000L)

            // 3. Reanudación real (CREATED -> STARTED): la 2ª petición queda retenida para comprobar el estado en vuelo.
            recordingResume.set(true)
            withContext(Dispatchers.Main) { owner.registry.currentState = Lifecycle.State.STARTED }
            assertTrue(
                "pollStops debe lanzar una nueva petición al caducar (fresh=10, stale=60, margen=5, intervalo=120, edad=75)",
                withContext(Dispatchers.IO) { secondRequestStarted.await(5, TimeUnit.SECONDS) },
            )
            withTimeout(5_000L) {
                homeVm.state.first { it.favorites.singleOrNull()?.view == ArrivalsView.Error }
                detailVm.state.first { it.view == ArrivalsView.Error }
            }
            // Mientras la 2ª petición sigue en vuelo, ninguna superficie pudo presentar llegadas caducadas.
            assertFalse(homeViewsOnResume.toList().any { it is ArrivalsView.Live || it is ArrivalsView.Degraded })
            assertFalse(detailViewsOnResume.toList().any { it is ArrivalsView.Live || it is ArrivalsView.Degraded })

            // 4. Al completarse la 2ª petición, Inicio y Detalle recuperan Live con fetchedAtMs = t0 + 75_000.
            releaseSecondRequest.countDown()
            withTimeout(5_000L) {
                val homeLive = homeVm.state.first { it.favorites.singleOrNull()?.view is ArrivalsView.Live }
                    .favorites.single().view as ArrivalsView.Live
                val detailLive = detailVm.state.first { it.view is ArrivalsView.Live }
                    .view as ArrivalsView.Live
                assertEquals(t0 + 75_000L, homeLive.fetchedAtMs)
                assertEquals(t0 + 75_000L, detailLive.fetchedAtMs)
            }
            assertEquals(2, requests.get())

            withContext(Dispatchers.Main) { owner.registry.currentState = Lifecycle.State.DESTROYED }
            homePollJob.cancel()
            homeStateJob.cancel()
            detailStateJob.cancel()
        } finally {
            releaseSecondRequest.countDown()
            // Estos scopes no son hijos de runBlocking: deben terminar antes de resetMain.
            viewModelJobs.forEach { it.cancelAndJoin() }
            container.appScope.coroutineContext.job.cancelAndJoin()
            container.database.close()
        }
    }
}
