package eus.busdonostia.app.ui

import androidx.compose.ui.unit.dp
import eus.busdonostia.app.ui.theme.DesignTokens
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Tests JVM puros de visibilidad de la barra inferior (`visibleEntries` + IME), detección de
 * cambio de pestaña y contratos de insets/snackbar en `AppShell`.
 */
class AppShellNavigationLogicTest {
    private val tabRoutes = Destination.entries.map { it.route }.toSet()

    @Test
    fun barraVisibleSoloCuandoTodasLasEntradasSonPestanasRaizSinIme() {
        Destination.entries.forEach { dest ->
            assertTrue(
                "Debe mostrarse en la pestaña raíz ${dest.route}",
                shouldShowBottomDock(listOf(dest.route), tabRoutes, imeVisible = false),
            )
        }
        assertTrue(
            "Durante cambio entre dos pestañas raíz la barra sigue visible",
            shouldShowBottomDock(
                listOf(Destination.HOME.route, Destination.STOPS.route),
                tabRoutes,
                imeVisible = false,
            ),
        )
    }

    @Test
    fun barraOcultaEnDetalleYDurantePushOPop() {
        val detailRoutes = listOf(
            DetailRoutes.STOP,
            DetailRoutes.LINE,
            DetailRoutes.ALERT_NEW,
            DetailRoutes.SETTINGS,
        )
        detailRoutes.forEach { detail ->
            assertFalse(
                "Oculta en destino de detalle $detail",
                shouldShowBottomDock(listOf(detail), tabRoutes, imeVisible = false),
            )
            assertFalse(
                "Oculta durante push raíz -> $detail",
                shouldShowBottomDock(listOf(Destination.HOME.route, detail), tabRoutes, imeVisible = false),
            )
            assertFalse(
                "Oculta durante pop $detail -> raíz antes de terminar la transición",
                shouldShowBottomDock(listOf(detail, Destination.HOME.route), tabRoutes, imeVisible = false),
            )
        }
        assertFalse(
            "Oculta entre dos detalles",
            shouldShowBottomDock(listOf(DetailRoutes.LINE, DetailRoutes.STOP), tabRoutes, imeVisible = false),
        )
    }

    @Test
    fun barraOcultaConListaVaciaRutasNulasOImeVisible() {
        assertFalse(
            "Sin entradas visibles no debe mostrarse",
            shouldShowBottomDock(emptyList(), tabRoutes, imeVisible = false),
        )
        assertFalse(
            "Con ruta nula no debe mostrarse",
            shouldShowBottomDock(listOf(null), tabRoutes, imeVisible = false),
        )
        assertFalse(
            "Con mezcla de ruta raíz y nula no debe mostrarse",
            shouldShowBottomDock(listOf(Destination.HOME.route, null), tabRoutes, imeVisible = false),
        )
        assertFalse(
            "Con IME visible en pestaña raíz debe ocultarse",
            shouldShowBottomDock(listOf(Destination.STOPS.route), tabRoutes, imeVisible = true),
        )
        assertFalse(
            "Con IME visible en cambio de pestañas debe ocultarse",
            shouldShowBottomDock(
                listOf(Destination.HOME.route, Destination.LINES.route),
                tabRoutes,
                imeVisible = true,
            ),
        )
    }

    @Test
    fun detectaCambioDePestanaSoloEntreRutasRaiz() {
        assertTrue(isTabSwitchTransition(Destination.HOME.route, Destination.ALERTS.route, tabRoutes))
        assertTrue(isTabSwitchTransition(Destination.STOPS.route, Destination.LINES.route, tabRoutes))
        assertFalse(isTabSwitchTransition(Destination.HOME.route, DetailRoutes.STOP, tabRoutes))
        assertFalse(isTabSwitchTransition(DetailRoutes.STOP, Destination.HOME.route, tabRoutes))
        assertFalse(isTabSwitchTransition(DetailRoutes.LINE, DetailRoutes.STOP, tabRoutes))
        assertFalse(isTabSwitchTransition(null, Destination.HOME.route, tabRoutes))
        assertFalse(isTabSwitchTransition(Destination.HOME.route, null, tabRoutes))
    }

    @Test
    fun preservaContratoDeInsetRaizYSnackbarConYSinTeclado() {
        assertEquals(
            105.dp,
            resolveRootBottomDockInset(dockInset = 105.dp, systemBottomInset = 24.dp, imeVisible = false),
        )
        assertEquals(
            24.dp,
            resolveRootBottomDockInset(dockInset = 105.dp, systemBottomInset = 24.dp, imeVisible = true),
        )
        assertEquals(
            48.dp,
            resolveRootBottomDockInset(dockInset = 32.dp, systemBottomInset = 48.dp, imeVisible = false),
        )
        val expectedFabAllowance = DesignTokens.floatingDockHeight + DesignTokens.spacingLg
        assertEquals(
            81.dp,
            resolveSnackbarBottomClearance(
                visibleDockHeight = 105.dp,
                imeBottomInset = 0.dp,
                alertsFabObstacle = 0.dp,
                systemBottomInset = 24.dp,
            ),
        )
        assertEquals(
            44.dp,
            resolveSnackbarBottomClearance(
                visibleDockHeight = 68.dp,
                imeBottomInset = 0.dp,
                alertsFabObstacle = 0.dp,
                systemBottomInset = 24.dp,
            ),
        )
        assertEquals(
            232.dp,
            resolveSnackbarBottomClearance(
                visibleDockHeight = 68.dp,
                imeBottomInset = 280.dp,
                alertsFabObstacle = 0.dp,
                systemBottomInset = 48.dp,
            ),
        )
        // Durante push Mis avisos -> Nuevo aviso con dock parcialmente oculto: gana el obstáculo
        // estable del FAB (anclado a rootBottomInset) descontando una sola vez systemBottomInset.
        val fabObstacle = resolveAlertsFabObstacle(
            route = DetailRoutes.ALERT_NEW,
            visibleRoutes = listOf(Destination.ALERTS.route, DetailRoutes.ALERT_NEW),
            rootBottomInset = 144.dp,
            imeVisible = false,
            imeBottomInset = 0.dp,
        )
        assertEquals(144.dp + expectedFabAllowance, fabObstacle)
        assertEquals(
            (144.dp + expectedFabAllowance) - 48.dp,
            resolveSnackbarBottomClearance(
                visibleDockHeight = 60.dp,
                imeBottomInset = 0.dp,
                alertsFabObstacle = fabObstacle,
                systemBottomInset = 48.dp,
            ),
        )
        assertEquals(
            0.dp,
            resolveSnackbarBottomClearance(
                visibleDockHeight = 0.dp,
                imeBottomInset = 0.dp,
                alertsFabObstacle = 0.dp,
                systemBottomInset = 24.dp,
            ),
        )
        assertEquals(
            0.dp,
            resolveSnackbarBottomClearance(
                visibleDockHeight = 20.dp,
                imeBottomInset = 0.dp,
                alertsFabObstacle = 0.dp,
                systemBottomInset = 24.dp,
            ),
        )
        assertEquals(
            144.dp + expectedFabAllowance,
            resolveAlertsFabObstacle(
                route = Destination.ALERTS.route,
                visibleRoutes = listOf(Destination.ALERTS.route),
                rootBottomInset = 144.dp,
                imeVisible = false,
                imeBottomInset = 0.dp,
            ),
        )
        assertEquals(
            0.dp,
            resolveAlertsFabObstacle(
                route = DetailRoutes.ALERT_NEW,
                visibleRoutes = listOf(DetailRoutes.ALERT_NEW),
                rootBottomInset = 144.dp,
                imeVisible = false,
                imeBottomInset = 0.dp,
            ),
        )
        assertEquals(
            0.dp,
            resolveAlertsFabObstacle(
                route = Destination.ALERTS.route,
                visibleRoutes = listOf(Destination.ALERTS.route),
                rootBottomInset = 144.dp,
                imeVisible = true,
                imeBottomInset = 280.dp,
            ),
        )
    }
}
