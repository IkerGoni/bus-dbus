package eus.busdonostia.app.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import eus.busdonostia.app.ui.components.LocalBottomDockInset
import eus.busdonostia.app.ui.components.LocalReducedMotion
import eus.busdonostia.app.ui.components.rememberEffectiveMotionTokens
import eus.busdonostia.app.ui.theme.BusDonostiaTheme
import eus.busdonostia.app.ui.theme.DesignTokens
import eus.busdonostia.app.ui.theme.MotionTokens
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Verificación visual a nivel de píxeles en Robolectric (Skia nativa + reloj manual) de las
 * transiciones de producción de `AppShell`:
 * - Push opaco deslizante sin alpha sobre parallax de salida (sin filtrar la pantalla anterior).
 * - Pop simétrico opaco deslizante (sin filtrar la pantalla anterior).
 * - Barra inferior oculta durante todo el pop hasta que solo queden entradas visibles raíz.
 * - Padding/inset constante durante la transición.
 * - Reduced motion (`EnterTransition.None` / `ExitTransition.None`) inmediato sin fotogramas intermedios.
 *
 * Nota sobre captura en Robolectric 4.16.1 + API 35: `captureToImage()` agota el timeout de 2000 ms
 * en `WindowCapture_androidKt.forceRedraw` / PixelCopy (igual que documenta `DesignAwardMatrixTest`),
 * por lo que se renderiza la vista Compose directamente sobre un `Bitmap` ARGB_8888 con Skia NATIVE.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h640dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AppShellTransitionUiTest {
    @get:Rule
    val compose = createComposeRule()

    private val originColor = Color(0xFFD32F2F)
    private val detailColor = Color(0xFF1976D2)
    private val secondTabColor = Color(0xFF2E7D32)
    private val dockColor = Color(0xFFFFC107)

    private val viewportWidthPx = 360
    private val viewportHeightPx = 640
    private val rootDockInset = 81.dp
    private val systemBottomInset = 24.dp
    private val sampleRows = listOf(120, 320, 480)

    @Test
    fun pushDetalleEsOpacoSinFiltrarOrigenYMantieneInsetsEstables() {
        compose.mainClock.autoAdvance = false
        lateinit var navController: NavHostController
        lateinit var renderedView: View
        val observedHomeInsets = mutableListOf<Dp>()
        val observedDetailInsets = mutableListOf<Dp>()
        var latestShowDock = false

        compose.setContent {
            TransitionHarness(
                reducedMotion = false,
                onNavReady = { navController = it },
                onViewReady = { renderedView = it },
                onHomeInset = { observedHomeInsets += it },
                onDetailInset = { observedDetailInsets += it },
                onDockVisibleChanged = { latestShowDock = it },
            )
        }
        compose.mainClock.advanceTimeBy(MotionTokens.Transitions.DOCK_VISIBILITY_MS.toLong() + 100L)
        compose.waitForIdle()
        assertTrue("Al inicio en pestaña raíz la barra debe mostrarse", latestShowDock)

        compose.runOnUiThread {
            navController.navigate(DetailRoutes.stop("1"))
        }
        // Avanza exactamente a mitad del push (`detailSlideInMs = 260 ms` -> 130 ms).
        compose.mainClock.advanceTimeBy(MotionTokens.Navigation.DETAIL_SLIDE_IN_MS / 2L)
        compose.waitForIdle()

        assertFalse("Durante push a detalle la barra inferior debe estar oculta", latestShowDock)
        assertTrue(
            "El inset de la pantalla raíz no debe cambiar a mitad de push: $observedHomeInsets",
            observedHomeInsets.distinct() == listOf(rootDockInset),
        )
        assertTrue(
            "El inset del detalle debe ser el del sistema desde el primer fotograma: $observedDetailInsets",
            observedDetailInsets.distinct() == listOf(systemBottomInset),
        )

        val originBounds = compose.onNodeWithTag("origin-screen").fetchSemanticsNode().boundsInRoot
        val detailBounds = compose.onNodeWithTag("detail-screen").fetchSemanticsNode().boundsInRoot
        val detailLeftPx = detailBounds.left.toInt()
        assertTrue(
            "A mitad de push el origen debe hacer parallax hacia la izquierda (left=${originBounds.left})",
            originBounds.left < 0f,
        )
        assertTrue(
            "A mitad de push el detalle debe estar deslizando (left=$detailLeftPx dentro de (0, $viewportWidthPx))",
            detailLeftPx in 1 until (viewportWidthPx - 20),
        )

        val bitmap = captureViewportBitmap(renderedView)
        try {
            // Zona cubierta por el detalle: 100 % píxeles puros de detailColor, sin mezcla con originColor.
            val coveredStart = (detailLeftPx + 4).coerceAtMost(viewportWidthPx - 1)
            val coveredEnd = viewportWidthPx - 4
            assertTrue("Debe existir una franja cubierta comprobable", coveredEnd > coveredStart)
            for (y in sampleRows) {
                for (x in coveredStart..coveredEnd step 4) {
                    assertEquals(
                        "Píxel cubierto en ($x,$y) durante push no puede filtrar el origen",
                        detailColor.toArgb(),
                        bitmap.getPixel(x, y),
                    )
                }
            }

            // Zona descubierta a la izquierda: todavía visible el origen (parallax), sin hueco vacío.
            val uncoveredEnd = (detailLeftPx - 4).coerceAtLeast(0)
            assertTrue("Debe existir una franja descubierta del origen a mitad de push", uncoveredEnd >= 4)
            for (y in sampleRows) {
                for (x in 4..uncoveredEnd step 4) {
                    assertEquals(
                        "Píxel descubierto en ($x,$y) durante push debe mostrar el origen opaco",
                        originColor.toArgb(),
                        bitmap.getPixel(x, y),
                    )
                }
            }
        } finally {
            bitmap.recycle()
        }
    }

    @Test
    fun popDetalleEsOpacoYOcultaBarraHastaCompletarTransicion() {
        compose.mainClock.autoAdvance = false
        lateinit var navController: NavHostController
        lateinit var renderedView: View
        val observedHomeInsets = mutableListOf<Dp>()
        val observedDetailInsets = mutableListOf<Dp>()
        var latestShowDock = false

        compose.setContent {
            TransitionHarness(
                reducedMotion = false,
                onNavReady = { navController = it },
                onViewReady = { renderedView = it },
                onHomeInset = { observedHomeInsets += it },
                onDetailInset = { observedDetailInsets += it },
                onDockVisibleChanged = { latestShowDock = it },
            )
        }
        compose.mainClock.advanceTimeBy(MotionTokens.Transitions.DOCK_VISIBILITY_MS.toLong() + 100L)
        compose.waitForIdle()

        compose.runOnUiThread {
            navController.navigate(DetailRoutes.stop("1"))
        }
        compose.mainClock.advanceTimeBy(MotionTokens.Navigation.DETAIL_SLIDE_IN_MS.toLong() + 100L)
        compose.waitForIdle()
        assertFalse("Asentado en detalle la barra sigue oculta", latestShowDock)

        // Inicia pop hacia raíz.
        compose.runOnUiThread {
            navController.popBackStack()
        }
        // Mitad del pop (`detailSlideOutMs = 220 ms` -> 110 ms): el detalle aún está saliendo.
        compose.mainClock.advanceTimeBy(MotionTokens.Navigation.DETAIL_SLIDE_OUT_MS / 2L)
        compose.waitForIdle()

        assertFalse(
            "La barra inferior NO debe aparecer a mitad del pop mientras el detalle sigue en visibleEntries",
            latestShowDock,
        )
        assertTrue(
            "El nodo de la barra inferior no debe existir durante el pop",
            compose.onAllNodes(hasTestTag("bottom-dock-bar")).fetchSemanticsNodes().isEmpty(),
        )
        assertTrue(
            "El inset del detalle no debe cambiar a mitad de pop: $observedDetailInsets",
            observedDetailInsets.distinct() == listOf(systemBottomInset),
        )
        assertTrue(
            "El inset de la pantalla raíz debe mantenerse constante durante pop: $observedHomeInsets",
            observedHomeInsets.distinct() == listOf(rootDockInset),
        )

        val originBounds = compose.onNodeWithTag("origin-screen").fetchSemanticsNode().boundsInRoot
        val detailBounds = compose.onNodeWithTag("detail-screen").fetchSemanticsNode().boundsInRoot
        val detailLeftPx = detailBounds.left.toInt()
        assertTrue(
            "A mitad de pop el origen debe volver desde parallax izquierdo (left=${originBounds.left})",
            originBounds.left < 0f,
        )
        assertTrue(
            "A mitad de pop el detalle debe seguir saliendo hacia la derecha (left=$detailLeftPx)",
            detailLeftPx in 1 until (viewportWidthPx - 20),
        )

        val midPopBitmap = captureViewportBitmap(renderedView)
        try {
            // Zona todavía cubierta por el detalle saliente (derecha): 100 % detailColor opaco.
            val coveredStart = (detailLeftPx + 4).coerceAtMost(viewportWidthPx - 1)
            val coveredEnd = viewportWidthPx - 4
            assertTrue("Debe existir una franja cubierta por el detalle saliente", coveredEnd > coveredStart)
            for (y in sampleRows) {
                for (x in coveredStart..coveredEnd step 4) {
                    assertEquals(
                        "Píxel cubierto en ($x,$y) durante pop no puede filtrar el destino raíz",
                        detailColor.toArgb(),
                        midPopBitmap.getPixel(x, y),
                    )
                }
            }
            // Zona ya descubierta a la izquierda: 100 % originColor opaco (parallax inverso).
            val uncoveredEnd = (detailLeftPx - 4).coerceAtLeast(0)
            assertTrue("Debe existir una franja descubierta del destino raíz a mitad de pop", uncoveredEnd >= 4)
            for (y in sampleRows) {
                for (x in 4..uncoveredEnd step 4) {
                    assertEquals(
                        "Píxel descubierto en ($x,$y) durante pop debe mostrar el origen opaco",
                        originColor.toArgb(),
                        midPopBitmap.getPixel(x, y),
                    )
                }
            }
        } finally {
            midPopBitmap.recycle()
        }

        // Termina el pop y la animación independiente de la barra.
        compose.mainClock.advanceTimeBy(
            MotionTokens.Navigation.DETAIL_SLIDE_OUT_MS.toLong() +
                MotionTokens.Transitions.DOCK_VISIBILITY_MS.toLong() + 100L,
        )
        compose.waitForIdle()

        assertTrue("Al completar el pop la barra inferior debe volver a ser visible", latestShowDock)
        assertEquals(
            "El nodo de la barra inferior debe existir tras completar el pop",
            1,
            compose.onAllNodes(hasTestTag("bottom-dock-bar")).fetchSemanticsNodes().size,
        )
    }

    @Test
    fun reducedMotionCambiaInmediatamenteSinMezclaEnPushYPop() {
        compose.mainClock.autoAdvance = false
        lateinit var navController: NavHostController
        lateinit var renderedView: View
        var latestShowDock = false

        compose.setContent {
            TransitionHarness(
                reducedMotion = true,
                onNavReady = { navController = it },
                onViewReady = { renderedView = it },
                onHomeInset = {},
                onDetailInset = {},
                onDockVisibleChanged = { latestShowDock = it },
            )
        }
        compose.mainClock.advanceTimeBy(16L)
        compose.waitForIdle()
        assertTrue("Con reduced motion la barra aparece de inmediato en raíz", latestShowDock)

        compose.runOnUiThread {
            navController.navigate(DetailRoutes.stop("1"))
        }
        // Avance mínimo de fotogramas (64 ms << 260 ms): NavHost completa EnterTransition.None y actualiza visibleEntries.
        compose.mainClock.advanceTimeBy(64L)
        compose.waitForIdle()

        assertFalse("Con reduced motion la barra se oculta al instante en push", latestShowDock)
        assertEquals(
            "Con reduced motion el detalle entra sin desplazamiento",
            0f,
            compose.onNodeWithTag("detail-screen").fetchSemanticsNode().boundsInRoot.left,
            0f,
        )
        val afterPush = captureViewportBitmap(renderedView)
        try {
            for (y in sampleRows) {
                for (x in 4 until viewportWidthPx step 16) {
                    assertEquals(
                        "Con reduced motion toda la vista tras push debe ser detailColor ($x,$y)",
                        detailColor.toArgb(),
                        afterPush.getPixel(x, y),
                    )
                }
            }
        } finally {
            afterPush.recycle()
        }

        compose.runOnUiThread {
            navController.popBackStack()
        }
        // Avance mínimo de fotogramas (80 ms << 220 ms): NavHost completa pop None, emite visibleEntries raíz y recompone la barra.
        compose.mainClock.advanceTimeBy(64L)
        compose.waitForIdle()
        compose.mainClock.advanceTimeByFrame()
        compose.waitForIdle()

        assertTrue(
            "Con reduced motion la barra reaparece al instante en pop (visibleEntries=${navController.visibleEntries.value.map { it.destination.route }})",
            latestShowDock,
        )
        assertEquals(
            "Con reduced motion el nodo de la barra inferior existe tras pop",
            1,
            compose.onAllNodes(hasTestTag("bottom-dock-bar")).fetchSemanticsNodes().size,
        )
        assertEquals(
            "Con reduced motion el destino raíz vuelve sin desplazamiento",
            0f,
            compose.onNodeWithTag("origin-screen").fetchSemanticsNode().boundsInRoot.left,
            0f,
        )
        val afterPop = captureViewportBitmap(renderedView)
        try {
            for (y in sampleRows) {
                for (x in 4 until viewportWidthPx step 16) {
                    assertEquals(
                        "Con reduced motion toda la vista tras pop debe ser originColor ($x,$y)",
                        originColor.toArgb(),
                        afterPop.getPixel(x, y),
                    )
                }
            }
        } finally {
            afterPop.recycle()
        }
    }

    @Test
    fun cambioEntrePestanasMantieneBarraVisibleYOcultaConIme() {
        compose.mainClock.autoAdvance = false
        lateinit var navController: NavHostController
        val imeState = mutableStateOf(false)
        var latestShowDock = false

        compose.setContent {
            TransitionHarness(
                reducedMotion = false,
                imeVisible = imeState.value,
                onNavReady = { navController = it },
                onViewReady = {},
                onHomeInset = {},
                onDetailInset = {},
                onDockVisibleChanged = { latestShowDock = it },
            )
        }
        compose.mainClock.advanceTimeBy(MotionTokens.Transitions.DOCK_VISIBILITY_MS.toLong() + 100L)
        compose.waitForIdle()
        assertTrue(latestShowDock)

        compose.runOnUiThread {
            navController.navigate(Destination.STOPS.route)
        }
        // A mitad del fade entre pestañas (`bottomTabFadeInMs = 150 ms` -> 75 ms).
        compose.mainClock.advanceTimeBy(MotionTokens.Navigation.BOTTOM_TAB_FADE_IN_MS / 2L)
        compose.waitForIdle()
        assertTrue("Durante cambio entre pestañas raíz la barra permanece visible", latestShowDock)

        compose.runOnUiThread { imeState.value = true }
        compose.mainClock.advanceTimeBy(MotionTokens.Transitions.DOCK_VISIBILITY_MS.toLong() + 50L)
        compose.waitForIdle()
        assertFalse("Con IME visible la barra debe ocultarse", latestShowDock)
    }

    private fun captureViewportBitmap(view: View): Bitmap {
        val bounds = compose.onNodeWithTag("transition-viewport").fetchSemanticsNode().boundsInRoot
        val width = bounds.width.toInt()
        val height = bounds.height.toInt()
        return compose.runOnIdle {
            Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also { bitmap ->
                val canvas = Canvas(bitmap)
                canvas.translate(-bounds.left, -bounds.top)
                view.draw(canvas)
            }
        }
    }

    @Composable
    private fun TransitionHarness(
        reducedMotion: Boolean,
        imeVisible: Boolean = false,
        onNavReady: (NavHostController) -> Unit,
        onViewReady: (View) -> Unit,
        onHomeInset: (Dp) -> Unit,
        onDetailInset: (Dp) -> Unit,
        onDockVisibleChanged: (Boolean) -> Unit,
    ) {
        BusDonostiaTheme(darkTheme = false) {
            CompositionLocalProvider(LocalReducedMotion provides reducedMotion) {
                val view = LocalView.current
                SideEffect { onViewReady(view) }
                val navController = rememberNavController()
                onNavReady(navController)
                val tabRoutes = remember { Destination.entries.map { it.route }.toSet() }
                val visibleEntries by navController.visibleEntries.collectAsStateWithLifecycle()
                val showDock = shouldShowBottomDock(
                    visibleRoutes = visibleEntries.map { it.destination.route },
                    tabRoutes = tabRoutes,
                    imeVisible = imeVisible,
                )
                SideEffect { onDockVisibleChanged(showDock) }
                val motion = rememberEffectiveMotionTokens()
                val transitions = appNavTransitions(
                    tabRoutes = tabRoutes,
                    motion = motion,
                    reducedMotion = reducedMotion,
                )
                val effectiveRootInset = resolveRootBottomDockInset(
                    dockInset = rootDockInset,
                    systemBottomInset = systemBottomInset,
                    imeVisible = imeVisible,
                )

                Box(
                    modifier = Modifier
                        .requiredSize(viewportWidthPx.dp, viewportHeightPx.dp)
                        .testTag("transition-viewport"),
                ) {
                    NavHost(
                        navController = navController,
                        startDestination = Destination.HOME.route,
                        modifier = Modifier.fillMaxSize(),
                        enterTransition = transitions.enterTransition,
                        exitTransition = transitions.exitTransition,
                        popEnterTransition = transitions.popEnterTransition,
                        popExitTransition = transitions.popExitTransition,
                    ) {
                        composable(Destination.HOME.route) {
                            CompositionLocalProvider(LocalBottomDockInset provides effectiveRootInset) {
                                onHomeInset(LocalBottomDockInset.current)
                                AppDestinationContainer(
                                    modifier = Modifier.testTag("origin-screen"),
                                    backgroundColor = originColor,
                                ) {
                                    Box(Modifier.fillMaxSize())
                                }
                            }
                        }
                        composable(Destination.STOPS.route) {
                            CompositionLocalProvider(LocalBottomDockInset provides effectiveRootInset) {
                                AppDestinationContainer(
                                    modifier = Modifier.testTag("second-tab-screen"),
                                    backgroundColor = secondTabColor,
                                ) {
                                    Box(Modifier.fillMaxSize())
                                }
                            }
                        }
                        composable(DetailRoutes.STOP) {
                            CompositionLocalProvider(LocalBottomDockInset provides systemBottomInset) {
                                onDetailInset(LocalBottomDockInset.current)
                                AppDestinationContainer(
                                    modifier = Modifier.testTag("detail-screen"),
                                    backgroundColor = detailColor,
                                ) {
                                    Box(Modifier.fillMaxSize())
                                }
                            }
                        }
                    }

                    AnimatedVisibility(
                        visible = showDock,
                        enter = bottomDockEnterTransition(motion = motion, reducedMotion = reducedMotion),
                        exit = bottomDockExitTransition(motion = motion, reducedMotion = reducedMotion),
                        modifier = Modifier.align(Alignment.BottomCenter),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(DesignTokens.floatingDockHeight)
                                .background(dockColor)
                                .testTag("bottom-dock-bar"),
                        )
                    }
                }
            }
        }
    }
}
