package eus.busdonostia.app.ui

import android.content.Context
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.test.core.app.ApplicationProvider
import eus.busdonostia.app.R
import eus.busdonostia.app.ui.components.LocalBottomDockInset
import eus.busdonostia.app.ui.components.LocalReducedMotion
import eus.busdonostia.app.ui.components.rememberEffectiveMotionTokens
import eus.busdonostia.app.ui.theme.BusDonostiaTheme
import eus.busdonostia.app.ui.theme.DesignTokens
import eus.busdonostia.app.ui.theme.MotionTokens
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Pruebas de regresión contra el layout/host de producción (`AppShellScaffoldLayout`):
 * - El snackbar con acción «Deshacer» no solapa la parte visible del dock durante sus 200 ms de
 *   salida (tanto al navegar desde Mis avisos con FAB como desde otra pestaña raíz sin FAB).
 * - Con IME abierto de altura conocida, el snackbar queda por encima del teclado y descuenta la
 *   reserva inferior que ya aplica `Scaffold` (sin doble suma).
 * - El padding del `NavHost` (`viewportPadding`) permanece estable durante la transición.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h640dp-mdpi")
class AppShellSnackbarRegressionUiTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    private val navBarPx = 48
    private val imeHeightPx = 280
    private val navBarDp = 48.dp
    private val imeHeightDp = 280.dp

    @Test
    fun snackbarDeshacerNoSolapaDockDuranteSalidaDesdeMisAvisosYDesdeInicio() {
        compose.mainClock.autoAdvance = false
        lateinit var navController: NavHostController
        lateinit var hostView: View
        val snackbar = SnackbarHostState()
        val observedViewportPaddings = mutableListOf<PaddingValues>()
        val showSnackbarTrigger = mutableStateOf(false)

        compose.setContent {
            ProductionShellHarness(
                startDestination = Destination.ALERTS.route,
                snackbarHostState = snackbar,
                showUndoSnackbar = showSnackbarTrigger.value,
                onNavReady = { navController = it },
                onViewReady = { hostView = it },
                onViewportPadding = { observedViewportPaddings += it },
            )
        }
        compose.mainClock.advanceTimeBy(MotionTokens.Transitions.DOCK_VISIBILITY_MS.toLong() + 100L)
        compose.waitForIdle()

        dispatchInsets(hostView, navBarBottom = navBarPx, imeBottom = 0, imeVisible = false)
        compose.mainClock.advanceTimeBy(MotionTokens.Transitions.DOCK_VISIBILITY_MS.toLong() + 100L)
        compose.waitForIdle()

        compose.runOnUiThread { showSnackbarTrigger.value = true }
        compose.mainClock.advanceTimeByFrame()
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(300L)
        compose.waitForIdle()

        val undoLabel = context.getString(R.string.undo)
        val rootBounds = compose.onNodeWithTag("shell-root").getUnclippedBoundsInRoot()
        val alertsDockBounds = compose.onNodeWithTag("app-shell-bottom-dock").getUnclippedBoundsInRoot()
        val alertsUndoBounds = compose.onNodeWithText(undoLabel).getUnclippedBoundsInRoot()
        val fabAllowance = DesignTokens.floatingDockHeight + DesignTokens.spacingLg

        // Estado estable en Mis avisos: encima del dock y de la reserva del FAB, sin doble inset.
        assertTrue(
            "En Mis avisos el snackbar (${alertsUndoBounds.bottom}) debe quedar encima del dock (${alertsDockBounds.top}) + FAB ($fabAllowance)",
            alertsUndoBounds.bottom <= alertsDockBounds.top - fabAllowance,
        )
        assertTrue(
            "En Mis avisos el snackbar (${alertsUndoBounds.bottom}) no debe duplicar el inset del Scaffold ($navBarDp)",
            alertsUndoBounds.bottom > alertsDockBounds.top - fabAllowance - navBarDp,
        )

        // Navega mediante FAB a AlertEditScreen: pausa a mitad de salida del dock (50 ms de 200 ms).
        observedViewportPaddings.clear()
        compose.runOnUiThread { navController.navigate(DetailRoutes.alertNew()) }
        compose.mainClock.advanceTimeBy(50L)
        compose.waitForIdle()

        val midPushDockBounds = compose.onNodeWithTag("app-shell-bottom-dock").getUnclippedBoundsInRoot()
        val midPushUndoBounds = compose.onNodeWithText(undoLabel).getUnclippedBoundsInRoot()
        assertTrue(
            "A los 50 ms de salida el dock aún sobresale por encima de la barra del sistema (top=${midPushDockBounds.top}, sysTop=${rootBounds.bottom - navBarDp})",
            midPushDockBounds.top < rootBounds.bottom - navBarDp,
        )
        assertTrue(
            "Durante la salida desde Mis avisos, Deshacer (${midPushUndoBounds.bottom}) no puede solapar el dock saliente (top=${midPushDockBounds.top})",
            midPushUndoBounds.bottom <= midPushDockBounds.top,
        )
        assertEquals(
            "El viewportPadding del NavHost no debe variar a mitad de transición",
            1,
            observedViewportPaddings.distinct().size,
        )

        // Completa la salida y vuelve a Inicio (pestaña raíz sin FAB) para aislar la reserva del dock.
        compose.mainClock.advanceTimeBy(MotionTokens.Navigation.DETAIL_SLIDE_IN_MS.toLong() + 100L)
        compose.waitForIdle()
        assertTrue(
            "Al finalizar el push el dock desaparece del árbol",
            compose.onAllNodes(hasTestTag("app-shell-bottom-dock")).fetchSemanticsNodes().isEmpty(),
        )
        val settledDetailUndoBounds = compose.onNodeWithText(undoLabel).getUnclippedBoundsInRoot()
        assertTrue(
            "Asentado en detalle el snackbar (${settledDetailUndoBounds.bottom}) despeja el inset inferior (${rootBounds.bottom - navBarDp})",
            settledDetailUndoBounds.bottom <= rootBounds.bottom - navBarDp,
        )
        assertTrue(
            "Asentado en detalle el snackbar (${settledDetailUndoBounds.bottom}) no suma doble inset ($navBarDp)",
            settledDetailUndoBounds.bottom > rootBounds.bottom - navBarDp * 2,
        )

        // Cambia a Inicio (sin FAB), asienta y hace push a parada: el snackbar tampoco puede solapar el dock saliente.
        compose.runOnUiThread {
            navController.popBackStack()
            navController.navigate(Destination.HOME.route)
        }
        compose.mainClock.advanceTimeBy(
            MotionTokens.Navigation.DETAIL_SLIDE_OUT_MS.toLong() +
                MotionTokens.Transitions.DOCK_VISIBILITY_MS.toLong() + 200L,
        )
        compose.waitForIdle()

        compose.runOnUiThread { navController.navigate(DetailRoutes.stop("1")) }
        compose.mainClock.advanceTimeBy(50L)
        compose.waitForIdle()

        val midHomePushDockBounds = compose.onNodeWithTag("app-shell-bottom-dock").getUnclippedBoundsInRoot()
        val midHomePushUndoBounds = compose.onNodeWithText(undoLabel).getUnclippedBoundsInRoot()
        assertTrue(
            "Desde Inicio (sin FAB) el dock aún sobresale a los 50 ms (top=${midHomePushDockBounds.top})",
            midHomePushDockBounds.top < rootBounds.bottom - navBarDp,
        )
        assertTrue(
            "Desde Inicio (sin FAB), Deshacer (${midHomePushUndoBounds.bottom}) no puede solapar el dock saliente (top=${midHomePushDockBounds.top})",
            midHomePushUndoBounds.bottom <= midHomePushDockBounds.top,
        )
        assertTrue(
            "Desde Inicio (sin FAB), Deshacer (${midHomePushUndoBounds.bottom}) descuenta el inset del Scaffold ($navBarDp)",
            midHomePushUndoBounds.bottom > midHomePushDockBounds.top - navBarDp,
        )
    }

    @Test
    fun snackbarDeshacerQuedaEncimaDelImeSinSumarDobleInsetDelScaffold() {
        compose.mainClock.autoAdvance = false
        lateinit var hostView: View
        val snackbar = SnackbarHostState()
        val showSnackbarTrigger = mutableStateOf(false)

        compose.setContent {
            ProductionShellHarness(
                startDestination = Destination.STOPS.route,
                snackbarHostState = snackbar,
                showUndoSnackbar = showSnackbarTrigger.value,
                onNavReady = {},
                onViewReady = { hostView = it },
                onViewportPadding = {},
            )
        }
        compose.mainClock.advanceTimeBy(MotionTokens.Transitions.DOCK_VISIBILITY_MS.toLong() + 100L)
        compose.waitForIdle()

        dispatchInsets(hostView, navBarBottom = navBarPx, imeBottom = 0, imeVisible = false)
        compose.runOnUiThread { showSnackbarTrigger.value = true }
        compose.mainClock.advanceTimeByFrame()
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(300L)
        compose.waitForIdle()

        val undoLabel = context.getString(R.string.undo)
        val rootBounds = compose.onNodeWithTag("shell-root").getUnclippedBoundsInRoot()

        // Abre el teclado con altura conocida (280 dp) manteniendo navigationBars = 48 dp.
        dispatchInsets(hostView, navBarBottom = navBarPx, imeBottom = imeHeightPx, imeVisible = true)
        // A mitad de salida del dock (50 ms) con IME ya abierto.
        compose.mainClock.advanceTimeBy(50L)
        compose.waitForIdle()

        val imeTop = rootBounds.bottom - imeHeightDp
        val midImeUndoBounds = compose.onNodeWithText(undoLabel).getUnclippedBoundsInRoot()
        assertTrue(
            "A mitad de salida del dock con IME, Deshacer (${midImeUndoBounds.bottom}) debe quedar encima del IME (top=$imeTop)",
            midImeUndoBounds.bottom <= imeTop,
        )
        assertTrue(
            "Con IME abierto, Deshacer (${midImeUndoBounds.bottom}) debe descontar el inset del Scaffold ($navBarDp) sin doble suma (límite=${imeTop - navBarDp})",
            midImeUndoBounds.bottom > imeTop - navBarDp,
        )

        // Estado estable con IME abierto y dock completamente retirado.
        compose.mainClock.advanceTimeBy(MotionTokens.Transitions.DOCK_VISIBILITY_MS.toLong() + 100L)
        compose.waitForIdle()
        assertTrue(
            "Con IME estable el dock debe estar oculto",
            compose.onAllNodes(hasTestTag("app-shell-bottom-dock")).fetchSemanticsNodes().isEmpty(),
        )
        val steadyImeUndoBounds = compose.onNodeWithText(undoLabel).getUnclippedBoundsInRoot()
        assertTrue(
            "En estado estable con IME, Deshacer (${steadyImeUndoBounds.bottom}) debe quedar encima del teclado (top=$imeTop)",
            steadyImeUndoBounds.bottom <= imeTop,
        )
        assertTrue(
            "En estado estable con IME, Deshacer (${steadyImeUndoBounds.bottom}) no puede sumar dos veces el inset del Scaffold ($navBarDp)",
            steadyImeUndoBounds.bottom > imeTop - navBarDp,
        )

        // Cierra el IME y verifica que vuelve a posarse justo sobre el dock sin doble inset.
        dispatchInsets(hostView, navBarBottom = navBarPx, imeBottom = 0, imeVisible = false)
        compose.mainClock.advanceTimeBy(MotionTokens.Transitions.DOCK_VISIBILITY_MS.toLong() + 100L)
        compose.waitForIdle()

        val restoredDockBounds = compose.onNodeWithTag("app-shell-bottom-dock").getUnclippedBoundsInRoot()
        val restoredUndoBounds = compose.onNodeWithText(undoLabel).getUnclippedBoundsInRoot()
        assertTrue(
            "Al cerrar el IME, Deshacer (${restoredUndoBounds.bottom}) queda sobre el dock (top=${restoredDockBounds.top})",
            restoredUndoBounds.bottom <= restoredDockBounds.top,
        )
        assertTrue(
            "Al cerrar el IME, Deshacer (${restoredUndoBounds.bottom}) no duplica el inset del Scaffold ($navBarDp)",
            restoredUndoBounds.bottom > restoredDockBounds.top - navBarDp,
        )
    }

    private fun dispatchInsets(view: View, navBarBottom: Int, imeBottom: Int, imeVisible: Boolean) {
        compose.runOnUiThread {
            val insets = WindowInsetsCompat.Builder()
                .setInsets(WindowInsetsCompat.Type.statusBars(), Insets.of(0, 24, 0, 0))
                .setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.of(0, 0, 0, navBarBottom))
                .setInsets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, imeBottom))
                .setVisible(WindowInsetsCompat.Type.ime(), imeVisible)
                .build()
            ViewCompat.dispatchApplyWindowInsets(view, insets)
        }
    }

    @Composable
    private fun ProductionShellHarness(
        startDestination: String,
        snackbarHostState: SnackbarHostState,
        showUndoSnackbar: Boolean,
        onNavReady: (NavHostController) -> Unit,
        onViewReady: (View) -> Unit,
        onViewportPadding: (PaddingValues) -> Unit,
    ) {
        val message = context.getString(R.string.alert_deleted)
        val undoLabel = context.getString(R.string.undo)
        LaunchedEffect(showUndoSnackbar) {
            if (showUndoSnackbar) {
                snackbarHostState.showSnackbar(
                    message = message,
                    actionLabel = undoLabel,
                    duration = SnackbarDuration.Indefinite,
                )
            }
        }

        BusDonostiaTheme(darkTheme = false) {
            CompositionLocalProvider(
                LocalReducedMotion provides false,
                LocalDensity provides Density(1f),
            ) {
                val view = LocalView.current
                SideEffect { onViewReady(view) }
                val navController = rememberNavController()
                onNavReady(navController)
                var currentTab by remember { mutableStateOf(startDestination) }
                val route = navController.currentBackStackEntryAsState().value?.destination?.route
                val visibleEntries by navController.visibleEntries.collectAsStateWithLifecycle()
                val tabRoutes = remember { Destination.entries.map { it.route }.toSet() }
                LaunchedEffect(route) {
                    if (route in tabRoutes) currentTab = checkNotNull(route)
                }
                val motion = rememberEffectiveMotionTokens()
                val transitions = appNavTransitions(
                    tabRoutes = tabRoutes,
                    motion = motion,
                    reducedMotion = false,
                )

                AppShellScaffoldLayout(
                    route = route,
                    visibleRoutes = visibleEntries.map { it.destination.route },
                    currentTab = currentTab,
                    tabRoutes = tabRoutes,
                    alertBadge = 0,
                    snackbarHostState = snackbarHostState,
                    onSelectTab = {},
                    modifier = Modifier.testTag("shell-root"),
                ) { viewportPadding, rootBottomInset, detailBottomInset ->
                    SideEffect { onViewportPadding(viewportPadding) }
                    NavHost(
                        navController = navController,
                        startDestination = startDestination,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(viewportPadding),
                        enterTransition = transitions.enterTransition,
                        exitTransition = transitions.exitTransition,
                        popEnterTransition = transitions.popEnterTransition,
                        popExitTransition = transitions.popExitTransition,
                    ) {
                        composable(Destination.ALERTS.route) {
                            CompositionLocalProvider(LocalBottomDockInset provides rootBottomInset) {
                                AppDestinationContainer { Box(Modifier.fillMaxSize()) }
                            }
                        }
                        composable(Destination.HOME.route) {
                            CompositionLocalProvider(LocalBottomDockInset provides rootBottomInset) {
                                AppDestinationContainer { Box(Modifier.fillMaxSize()) }
                            }
                        }
                        composable(Destination.STOPS.route) {
                            CompositionLocalProvider(LocalBottomDockInset provides rootBottomInset) {
                                AppDestinationContainer { Box(Modifier.fillMaxSize()) }
                            }
                        }
                        composable(DetailRoutes.ALERT_NEW) {
                            CompositionLocalProvider(LocalBottomDockInset provides detailBottomInset) {
                                AppDestinationContainer { Box(Modifier.fillMaxSize()) }
                            }
                        }
                        composable(DetailRoutes.STOP) {
                            CompositionLocalProvider(LocalBottomDockInset provides detailBottomInset) {
                                AppDestinationContainer { Box(Modifier.fillMaxSize()) }
                            }
                        }
                    }
                }
            }
        }
    }
}
