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
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpRect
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
import eus.busdonostia.app.domain.AlertDetail
import eus.busdonostia.app.domain.AlertItem
import eus.busdonostia.app.domain.AlertRule
import eus.busdonostia.app.domain.ComputedAlertStatus
import eus.busdonostia.app.ui.alerts.AlertEditorRequest
import eus.busdonostia.app.ui.alerts.AlertEditorSheet
import eus.busdonostia.app.ui.alerts.AlertsContentView
import eus.busdonostia.app.ui.alerts.AlertsUiState
import eus.busdonostia.app.ui.components.LocalBottomDockInset
import eus.busdonostia.app.ui.components.LocalReducedMotion
import eus.busdonostia.app.ui.components.rememberEffectiveMotionTokens
import eus.busdonostia.app.data.system.SystemStatus
import eus.busdonostia.app.ui.theme.BusDonostiaTheme
import eus.busdonostia.app.ui.theme.DesignTokens
import eus.busdonostia.app.ui.theme.MotionTokens
import kotlin.math.min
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

        // Navega desde Mis avisos a Ajustes: pausa a mitad de salida del dock (50 ms de 200 ms).
        observedViewportPaddings.clear()
        compose.runOnUiThread { navController.navigate(DetailRoutes.SETTINGS) }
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

    @Test
    fun snackbarDeshacerNoSolapaFabSalienteRealDeMisAvisosDurantePushYFabAbreHoja() {
        compose.mainClock.autoAdvance = false
        lateinit var hostView: View
        val snackbar = SnackbarHostState()
        val alertsState = mutableStateOf(
            AlertsUiState(
                loading = false,
                active = listOf(
                    activeAlert("alert-1", "Miramon"),
                    activeAlert("alert-2", "Altza"),
                ),
            ),
        )
        val showSnackbarTrigger = mutableStateOf(false)
        val observedViewportPaddings = mutableListOf<PaddingValues>()
        val openedEditorRequests = mutableListOf<AlertEditorRequest>()

        compose.setContent {
            RealAlertsFabShellHarness(
                alertsState = alertsState,
                snackbarHostState = snackbar,
                showUndoSnackbar = showSnackbarTrigger.value,
                onOpenEditor = { openedEditorRequests += it },
                onViewReady = { hostView = it },
                onViewportPadding = { observedViewportPaddings += it },
            )
        }
        compose.mainClock.advanceTimeBy(MotionTokens.Transitions.DOCK_VISIBILITY_MS.toLong() + 100L)
        compose.waitForIdle()

        dispatchInsets(hostView, navBarBottom = navBarPx, imeBottom = 0, imeVisible = false)
        compose.mainClock.advanceTimeBy(MotionTokens.Transitions.DOCK_VISIBILITY_MS.toLong() + 100L)
        compose.waitForIdle()

        val deletedMessage = context.getString(R.string.alert_deleted)
        val undoLabel = context.getString(R.string.undo)
        val newAlertLabel = context.getString(R.string.alerts_new)
        val steadyDockBounds = compose.onNodeWithTag("app-shell-bottom-dock").getUnclippedBoundsInRoot()

        // 1. El FAB real de Mis avisos abre la hoja única (New()) en vez de empujar una ruta alert/new.
        alertsFabNode(newAlertLabel).performSemanticsAction(SemanticsActions.OnClick)
        compose.mainClock.advanceTimeByFrame()
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(500L)
        compose.waitForIdle()
        assertEquals(listOf(AlertEditorRequest.New()), openedEditorRequests)
        compose.onNodeWithTag("alert-editor-sheet").assertExists()

        // Cierra la hoja y simula borrado tras editar (queda 1 aviso activo, el FAB sigue visible y aparece el snackbar).
        compose.runOnUiThread {
            alertsState.value = alertsState.value.copy(
                active = alertsState.value.active.drop(1),
            )
            showSnackbarTrigger.value = true
        }
        compose.mainClock.advanceTimeByFrame()
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(300L)
        compose.waitForIdle()
        assertEquals("Debe quedar exactamente 1 aviso activo tras borrar uno", 1, alertsState.value.active.size)

        // En estado estable, el snackbar real (superficie) ya queda sobre el FAB real sin doble inset.
        val steadyFabBounds = alertsFabBounds(newAlertLabel)
        val steadySurfaceBounds = snackbarSurfaceBounds(deletedMessage, undoLabel)
        assertTrue(
            "En Mis avisos estable la superficie del snackbar (${steadySurfaceBounds.bottom}) debe quedar por encima del FAB real (top=${steadyFabBounds.top})",
            steadySurfaceBounds.bottom <= steadyFabBounds.top,
        )

        // 2. Pulsa Ajustes en Mis avisos y detiene el reloj a 65 ms del push (dock parcialmente oculto y FAB aún expuesto).
        observedViewportPaddings.clear()
        compose.onNodeWithContentDescription(context.getString(R.string.settings_open))
            .performSemanticsAction(SemanticsActions.OnClick)
        compose.mainClock.advanceTimeBy(65L)
        compose.waitForIdle()

        val rootBounds = compose.onNodeWithTag("shell-root").getUnclippedBoundsInRoot()
        val midDockBounds = compose.onNodeWithTag("app-shell-bottom-dock").getUnclippedBoundsInRoot()
        val midFabBounds = alertsFabBounds(newAlertLabel)
        val midDetailBounds = compose.onNodeWithTag("settings-detail-screen").getUnclippedBoundsInRoot()
        val midSurfaceBounds = snackbarSurfaceBounds(deletedMessage, undoLabel)

        // Comprueba que el fotograma elegido tiene el dock parcialmente oculto y el FAB real expuesto horizontalmente bajo la superficie del snackbar.
        assertTrue(
            "A los 65 ms el dock debe estar parcialmente oculto (midTop=${midDockBounds.top}, steadyTop=${steadyDockBounds.top}, rootBottom=${rootBounds.bottom})",
            midDockBounds.top > steadyDockBounds.top && midDockBounds.top < rootBounds.bottom,
        )
        val exposedFabRight = min(midFabBounds.right.value, midDetailBounds.left.value).dp
        assertTrue(
            "A los 65 ms el FAB real debe seguir expuesto a la izquierda de Ajustes (fabLeft=${midFabBounds.left}, detailLeft=${midDetailBounds.left})",
            exposedFabRight > midFabBounds.left,
        )
        assertTrue(
            "La superficie del snackbar [${midSurfaceBounds.left}..${midSurfaceBounds.right}] debe intersectar horizontalmente el FAB expuesto [${midFabBounds.left}..$exposedFabRight]",
            midSurfaceBounds.right > midFabBounds.left && midSurfaceBounds.left < exposedFabRight,
        )

        // Criterio principal: la superficie del snackbar NO puede solapar verticalmente el FAB real saliente ni el dock saliente.
        assertTrue(
            "Durante push Mis avisos -> Ajustes (65 ms), la superficie del snackbar (bottom=${midSurfaceBounds.bottom}) no puede solapar el FAB real saliente (top=${midFabBounds.top})",
            midSurfaceBounds.bottom <= midFabBounds.top,
        )
        assertTrue(
            "Durante push (65 ms), la superficie del snackbar (bottom=${midSurfaceBounds.bottom}) también despeja el dock saliente (top=${midDockBounds.top})",
            midSurfaceBounds.bottom <= midDockBounds.top,
        )
        assertTrue(
            "Durante push (65 ms), la superficie del snackbar (bottom=${midSurfaceBounds.bottom}) no suma doble inset del Scaffold ($navBarDp)",
            midSurfaceBounds.bottom > midFabBounds.top - navBarDp,
        )
        assertEquals(
            "El viewportPadding del NavHost no debe variar durante el push",
            1,
            observedViewportPaddings.distinct().size,
        )

        // Al finalizar la transición en Ajustes, el dock y el FAB desaparecen y el snackbar baja limpiamente al inset de sistema.
        compose.mainClock.advanceTimeBy(MotionTokens.Navigation.DETAIL_SLIDE_IN_MS.toLong() + 100L)
        compose.waitForIdle()
        assertTrue(
            "Tras completar el push el dock desaparece",
            compose.onAllNodes(hasTestTag("app-shell-bottom-dock")).fetchSemanticsNodes().isEmpty(),
        )
        val settledSurfaceBounds = snackbarSurfaceBounds(deletedMessage, undoLabel)
        assertTrue(
            "Asentado en Ajustes la superficie del snackbar (${settledSurfaceBounds.bottom}) despeja el inset inferior (${rootBounds.bottom - navBarDp})",
            settledSurfaceBounds.bottom <= rootBounds.bottom - navBarDp,
        )
        assertTrue(
            "Asentado en Ajustes la superficie del snackbar (${settledSurfaceBounds.bottom}) descuenta el inset de Scaffold sin doble suma",
            settledSurfaceBounds.bottom > rootBounds.bottom - navBarDp * 2,
        )
    }

    private fun alertsFabMatcher(newAlertLabel: String): SemanticsMatcher {
        val textMatches = compose.onAllNodes(hasClickAction() and hasText(newAlertLabel)).fetchSemanticsNodes()
        if (textMatches.size == 1) return hasClickAction() and hasText(newAlertLabel)
        // En Material 3 con reloj manual detenido, ExtendedFloatingActionButton expone el contenedor
        // clickable Role.Button (56 dp de alto) sin fusionar aún el texto del AnimatedVisibility interno.
        return SemanticsMatcher("realAlertsExtendedFab") { node ->
            node.config.contains(SemanticsActions.OnClick) &&
                node.config.contains(SemanticsProperties.Role) &&
                node.config[SemanticsProperties.Role] == Role.Button &&
                !node.config.contains(SemanticsProperties.Text) &&
                !node.config.contains(SemanticsProperties.ContentDescription) &&
                node.size.height == 56
        }
    }

    private fun alertsFabNode(newAlertLabel: String) = compose.onNode(alertsFabMatcher(newAlertLabel))

    private fun alertsFabBounds(newAlertLabel: String): DpRect = alertsFabNode(newAlertLabel).getUnclippedBoundsInRoot()

    private fun snackbarSurfaceBounds(deletedMessage: String, undoLabel: String): DpRect {
        val messageBounds = compose.onNodeWithText(deletedMessage).getUnclippedBoundsInRoot()
        val undoBounds = compose.onNodeWithText(undoLabel).getUnclippedBoundsInRoot()
        val hostNode = compose.onNodeWithTag("app-shell-snackbar-host").fetchSemanticsNode()
        // La superficie real de Material 3 Snackbar es el nodo contenedor (LiveRegion/Surface) que
        // envuelve mensaje + acción con altura >= 48 dp (incluye el relleno interno de la tarjeta).
        val messageNode = compose.onNodeWithText(deletedMessage).fetchSemanticsNode()
        val surfaceNode = generateSequence(messageNode.parent) { it.parent }
            .firstOrNull { node ->
                node.id != hostNode.id &&
                    node.boundsInRoot.left <= messageBounds.left.value + 1f &&
                    node.boundsInRoot.right >= undoBounds.right.value - 1f &&
                    node.boundsInRoot.bottom >= maxOf(messageBounds.bottom.value, undoBounds.bottom.value) - 1f &&
                    node.boundsInRoot.height >= 48f
            }
        val pxBounds = surfaceNode?.boundsInRoot
            ?: androidx.compose.ui.geometry.Rect(
                left = minOf(messageBounds.left.value, undoBounds.left.value),
                top = minOf(messageBounds.top.value, undoBounds.top.value),
                right = maxOf(messageBounds.right.value, undoBounds.right.value),
                bottom = maxOf(messageBounds.bottom.value, undoBounds.bottom.value),
            )
        return DpRect(
            left = pxBounds.left.dp,
            top = pxBounds.top.dp,
            right = pxBounds.right.dp,
            bottom = pxBounds.bottom.dp,
        )
    }

    private fun activeAlert(id: String, destination: String): AlertItem = AlertItem(
        rule = AlertRule(id, "1281", "Boulevard 15", "28", destination, 5, true, 1_700_000_000_000L),
        status = ComputedAlertStatus.ACTIVE,
        detail = AlertDetail.NONE,
        nextArrival = null,
        remainingMin = null,
    )

    @Composable
    private fun RealAlertsFabShellHarness(
        alertsState: State<AlertsUiState>,
        snackbarHostState: SnackbarHostState,
        showUndoSnackbar: Boolean,
        onOpenEditor: (AlertEditorRequest) -> Unit,
        onViewReady: (View) -> Unit,
        onViewportPadding: (PaddingValues) -> Unit,
    ) {
        val message = context.getString(R.string.alert_deleted)
        val undoLabel = context.getString(R.string.undo)
        var activeEditor by remember { mutableStateOf<AlertEditorRequest?>(null) }
        LaunchedEffect(showUndoSnackbar) {
            if (showUndoSnackbar) {
                activeEditor = null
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
                var currentTab by remember { mutableStateOf(Destination.ALERTS.route) }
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
                    alertBadge = alertsState.value.active.size,
                    snackbarHostState = snackbarHostState,
                    onSelectTab = {},
                    modifier = Modifier.testTag("shell-root"),
                ) { viewportPadding, rootBottomInset, detailBottomInset ->
                    SideEffect { onViewportPadding(viewportPadding) }
                    val currentRootInset by rememberUpdatedState(rootBottomInset)
                    val currentDetailInset by rememberUpdatedState(detailBottomInset)
                    CompositionLocalProvider(LocalAppSnackbarHostState provides snackbarHostState) {
                        NavHost(
                            navController = navController,
                            startDestination = Destination.ALERTS.route,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(viewportPadding),
                            enterTransition = transitions.enterTransition,
                            exitTransition = transitions.exitTransition,
                            popEnterTransition = transitions.popEnterTransition,
                            popExitTransition = transitions.popExitTransition,
                        ) {
                            composable(Destination.ALERTS.route) {
                                CompositionLocalProvider(LocalBottomDockInset provides currentRootInset) {
                                    AppDestinationContainer {
                                        AlertsContentView(
                                            state = alertsState.value,
                                            system = SystemStatus(notificationsEnabled = true, batteryUnrestricted = true),
                                            snackbar = snackbarHostState,
                                            onNewAlert = {
                                                val req = AlertEditorRequest.New()
                                                onOpenEditor(req)
                                                activeEditor = req
                                            },
                                            onEditAlert = { id ->
                                                val req = AlertEditorRequest.Edit(id)
                                                onOpenEditor(req)
                                                activeEditor = req
                                            },
                                            onChooseStop = {},
                                            onOpenSettings = { navController.navigate(DetailRoutes.SETTINGS) },
                                            onOpenNotificationSettings = {},
                                            onOpenChannelSettings = {},
                                            onRefresh = {},
                                            onSetActive = { _, _ -> },
                                        )
                                    }
                                }
                            }
                            composable(DetailRoutes.SETTINGS) {
                                CompositionLocalProvider(LocalBottomDockInset provides currentDetailInset) {
                                    AppDestinationContainer(modifier = Modifier.testTag("settings-detail-screen")) {
                                        Box(Modifier.fillMaxSize())
                                    }
                                }
                            }
                        }
                    }
                }
                activeEditor?.let { request ->
                    AlertEditorSheet(
                        request = request,
                        onDismiss = { activeEditor = null },
                    )
                }
            }
        }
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
                        composable(DetailRoutes.SETTINGS) {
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
