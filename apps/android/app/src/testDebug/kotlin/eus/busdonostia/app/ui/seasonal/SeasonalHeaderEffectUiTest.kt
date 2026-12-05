package eus.busdonostia.app.ui.seasonal

import android.app.Application
import android.content.Context
import android.provider.Settings
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.test.core.app.ApplicationProvider
import eus.busdonostia.app.data.inapp.DonostiaCalendar
import eus.busdonostia.app.domain.SeasonalConfig
import eus.busdonostia.app.domain.seasonal.SeasonalPlaybackTracker
import eus.busdonostia.app.ui.components.LocalReducedMotion
import eus.busdonostia.app.ui.theme.BusDonostiaTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class SeasonalHeaderEffectUiTest {
    @get:Rule
    val compose = createComposeRule()

    private class TestLifecycleOwner : LifecycleOwner {
        val registry = LifecycleRegistry(this).apply {
            currentState = Lifecycle.State.RESUMED
        }

        override val lifecycle: Lifecycle get() = registry
    }

    private fun christmasConfig(enabled: Boolean = true) = SeasonalConfig(
        enabled = enabled,
        effectId = "snow",
        startDate = "2026-12-25",
        endDate = "2026-12-26",
        timeZoneId = "Europe/Madrid",
    )

    @Test
    fun recalculaEnLasFronterasExactasDeVentanaMientrasInicioEstaVisible() {
        val cfg = christmasConfig()
        val (startMs, endMs) = DonostiaCalendar.dateRangeToEpochWindow(
            cfg.startDate,
            cfg.endDate,
            cfg.timeZoneId,
        )!!
        var clock by mutableLongStateOf(startMs - 1_000L)
        val waits = mutableListOf<Pair<Long, CompletableDeferred<Unit>>>()
        val tracker = SeasonalPlaybackTracker()

        compose.setContent {
            BusDonostiaTheme {
                CompositionLocalProvider(LocalReducedMotion provides true) {
                    SeasonalHeaderEffect(
                        config = cfg,
                        sessionId = 1L,
                        suppressed = false,
                        playbackTracker = tracker,
                        nowMs = { clock },
                        waitForBoundary = { waitMs ->
                            val signal = CompletableDeferred<Unit>()
                            waits += waitMs to signal
                            signal.await()
                        },
                    )
                }
            }
        }

        // Antes del inicio de ventana [startMs, endMs): efecto inactivo esperando frontera startMs
        compose.onAllNodesWithTag("seasonal-static-icon", useUnmergedTree = true).assertCountEquals(0)
        assertEquals(1, waits.size)
        assertEquals(1_000L, waits[0].first)

        // Al alcanzar exactamente startMs, el efecto se activa en caliente y programa endMs
        clock = startMs
        waits[0].second.complete(Unit)
        compose.onNodeWithTag("seasonal-static-icon", useUnmergedTree = true).assertExists()
        assertEquals(2, waits.size)
        assertEquals(endMs - startMs, waits[1].first)

        // Al alcanzar exactamente endMs, el efecto desaparece de inmediato
        clock = endMs
        waits[1].second.complete(Unit)
        compose.onAllNodesWithTag("seasonal-static-icon", useUnmergedTree = true).assertCountEquals(0)
        assertEquals(2, waits.size)
    }

    @Test
    fun cancelaDeInmediatoConSuppressedOnStopYSalidaDeComposicion() {
        val cfg = christmasConfig()
        val (startMs, endMs) = DonostiaCalendar.dateRangeToEpochWindow(
            cfg.startDate,
            cfg.endDate,
            cfg.timeZoneId,
        )!!
        val clock = startMs + 5_000L
        var cancellations = 0
        var activeWaits = 0
        var suppressed by mutableStateOf(false)
        var mounted by mutableStateOf(true)
        val owner = TestLifecycleOwner()
        val tracker = SeasonalPlaybackTracker()

        compose.setContent {
            BusDonostiaTheme {
                CompositionLocalProvider(
                    LocalLifecycleOwner provides owner,
                    LocalReducedMotion provides true,
                ) {
                    if (mounted) {
                        SeasonalHeaderEffect(
                            config = cfg,
                            sessionId = 1L,
                            suppressed = suppressed,
                            playbackTracker = tracker,
                            nowMs = { clock },
                            waitForBoundary = {
                                activeWaits++
                                try {
                                    CompletableDeferred<Unit>().await()
                                } catch (e: CancellationException) {
                                    cancellations++
                                    throw e
                                }
                            },
                        )
                    }
                }
            }
        }

        // Activo inicialmente con espera hacia endMs - clock
        compose.onNodeWithTag("seasonal-static-icon", useUnmergedTree = true).assertExists()
        // El contenedor estacional limpia la semántica para TalkBack (nulo en el árbol fusionado)
        compose.onAllNodesWithTag("seasonal-static-icon", useUnmergedTree = false).assertCountEquals(0)
        assertEquals(1, activeWaits)
        assertEquals(0, cancellations)

        // 1. Bloqueador / buscador / diálogo activo -> cancela espera y oculta efecto de inmediato
        suppressed = true
        compose.onAllNodesWithTag("seasonal-static-icon", useUnmergedTree = true).assertCountEquals(0)
        assertEquals(1, cancellations)

        suppressed = false
        compose.onNodeWithTag("seasonal-static-icon", useUnmergedTree = true).assertExists()
        assertEquals(2, activeWaits)

        // 2. Paso a background (`ON_STOP`) -> cancela espera y oculta efecto de inmediato
        compose.runOnUiThread {
            owner.registry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
            owner.registry.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
        }
        compose.onAllNodesWithTag("seasonal-static-icon", useUnmergedTree = true).assertCountEquals(0)
        assertEquals(2, cancellations)

        // 3. Reanudar y luego salir de composición (p. ej. navegar fuera de Inicio) -> cancela espera
        compose.runOnUiThread {
            owner.registry.handleLifecycleEvent(Lifecycle.Event.ON_START)
            owner.registry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
        }
        compose.onNodeWithTag("seasonal-static-icon", useUnmergedTree = true).assertExists()
        assertEquals(3, activeWaits)
        assertEquals(endMs > clock, true)

        mounted = false
        compose.onAllNodesWithTag("seasonal-static-icon", useUnmergedTree = true).assertCountEquals(0)
        assertEquals(3, cancellations)
    }

    @Test
    fun maximoUnaRafagaPorVentanaYSesionIncluyendoRecreacionYNuevaSesion() {
        val cfg = christmasConfig()
        val (startMs, _) = DonostiaCalendar.dateRangeToEpochWindow(
            cfg.startDate,
            cfg.endDate,
            cfg.timeZoneId,
        )!!
        val windowKey = "${cfg.effectId}:${cfg.startDate}:${cfg.endDate}:${cfg.timeZoneId}"
        val tracker = SeasonalPlaybackTracker()
        var sessionId by mutableLongStateOf(1L)
        var mounted by mutableStateOf(true)

        compose.setContent {
            BusDonostiaTheme {
                CompositionLocalProvider(LocalReducedMotion provides false) {
                    if (mounted) {
                        SeasonalHeaderEffect(
                            config = cfg,
                            sessionId = sessionId,
                            suppressed = false,
                            playbackTracker = tracker,
                            nowMs = { startMs + 10_000L },
                            waitForBoundary = { CompletableDeferred<Unit>().await() },
                        )
                    }
                }
            }
        }

        compose.waitForIdle()
        // La sesión 1 ya reclamó su única ráfaga para esta ventana
        assertFalse(tracker.tryClaimBurst(1L, windowKey))

        // Salir y recrear en la misma sesión no vuelve a habilitar otra ráfaga
        mounted = false
        compose.waitForIdle()
        mounted = true
        compose.waitForIdle()
        assertFalse(tracker.tryClaimBurst(1L, windowKey))

        // Una nueva sesión real de primer plano (background -> foreground) sí vuelve a reclamar una vez
        sessionId = 2L
        compose.waitForIdle()
        assertFalse(tracker.tryClaimBurst(2L, windowKey))
        // Una segunda llamada en la sesión 2 sigue siendo rechazada
        assertTrue(!tracker.tryClaimBurst(2L, windowKey))
    }

    @Test
    fun reducedMotionEnVivoEnOnResumeEInspectionModeMuestranIconoEstaticoSinAccionNiSemantica() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val cfg = christmasConfig()
        val (startMs, _) = DonostiaCalendar.dateRangeToEpochWindow(
            cfg.startDate,
            cfg.endDate,
            cfg.timeZoneId,
        )!!
        val owner = TestLifecycleOwner()
        val tracker = SeasonalPlaybackTracker()
        val previousScale = Settings.Global.getFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1f,
        )

        Settings.Global.putFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        try {
            compose.setContent {
                CompositionLocalProvider(LocalLifecycleOwner provides owner) {
                    BusDonostiaTheme {
                        SeasonalHeaderEffect(
                            config = cfg,
                            sessionId = 1L,
                            suppressed = false,
                            playbackTracker = tracker,
                            nowMs = { startMs + 10_000L },
                            waitForBoundary = { CompletableDeferred<Unit>().await() },
                        )
                    }
                }
            }

            compose.onAllNodesWithTag("seasonal-static-icon").assertCountEquals(0)

            // Simular vuelta de Ajustes del sistema tras activar "Quitar animaciones"
            Settings.Global.putFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
            compose.runOnUiThread {
                owner.registry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
                owner.registry.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
                owner.registry.handleLifecycleEvent(Lifecycle.Event.ON_START)
                owner.registry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
            }

            compose.onNodeWithTag("seasonal-static-icon", useUnmergedTree = true).assertExists()
            compose.onNodeWithTag("seasonal-static-icon", useUnmergedTree = true).assertHasNoClickAction()
        } finally {
            Settings.Global.putFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                previousScale,
            )
        }
    }

    @Test
    fun inspectionModeMuestraIconoEstaticoSinAnimacionInfinita() {
        val cfg = christmasConfig()
        val (startMs, _) = DonostiaCalendar.dateRangeToEpochWindow(
            cfg.startDate,
            cfg.endDate,
            cfg.timeZoneId,
        )!!
        compose.setContent {
            BusDonostiaTheme {
                CompositionLocalProvider(LocalInspectionMode provides true) {
                    SeasonalHeaderEffect(
                        config = cfg,
                        sessionId = 1L,
                        suppressed = false,
                        playbackTracker = SeasonalPlaybackTracker(),
                        nowMs = { startMs + 10_000L },
                        waitForBoundary = { CompletableDeferred<Unit>().await() },
                    )
                }
            }
        }
        compose.onNodeWithTag("seasonal-static-icon", useUnmergedTree = true).assertExists()
        compose.onNodeWithTag("seasonal-static-icon", useUnmergedTree = true).assertHasNoClickAction()
    }
}
