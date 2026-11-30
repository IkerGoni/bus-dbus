package eus.busdonostia.app.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import eus.busdonostia.app.ui.components.LocalBottomDockInset
import eus.busdonostia.app.ui.components.LocalReducedMotion
import eus.busdonostia.app.ui.components.LocalRootInsets
import eus.busdonostia.app.ui.components.RootInsets
import eus.busdonostia.app.ui.components.ScreenHeader
import eus.busdonostia.app.ui.components.StatusBarScrim
import eus.busdonostia.app.ui.components.compatibleBottomDockInset
import eus.busdonostia.app.ui.components.resolveRootInsets
import eus.busdonostia.app.ui.theme.BusDonostiaTheme
import eus.busdonostia.app.ui.theme.DesignTokens
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class RootInsetsContractTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `contrato raiz en pestana con teclado cerrado reserva dock mas barra inferior`() {
        val insets = resolveRootInsets(
            topBarInset = 24.dp,
            bottomBarInset = 48.dp,
            imeBottomInset = 0.dp,
            routeShowsDock = true,
            dockClearance = 96.dp,
        )

        assertTrue(insets.horizontalConsumedByShell)
        assertTrue(insets.dockVisible)
        assertEquals(24.dp, insets.topBar)
        assertEquals(48.dp, insets.bottomBar)
        assertEquals(144.dp, insets.bottomDock)
        assertEquals(144.dp, insets.bottomContent)
        assertEquals(144.dp, insets.bottomContentWithIme)
        assertEquals(
            144.dp,
            compatibleBottomDockInset(routeShowsDock = true, bottomBarInset = 48.dp, imeBottomInset = 0.dp, dockClearance = 96.dp),
        )
    }

    @Test
    fun `contrato raiz con teclado abierto oculta dock y evita doble suma vertical`() {
        val midIme = 60.dp
        val fullIme = 300.dp

        val compatMid = compatibleBottomDockInset(routeShowsDock = true, bottomBarInset = 48.dp, imeBottomInset = midIme, dockClearance = 96.dp)
        assertEquals("Durante animacion IME + compatible debe igualar altura de dock", 144.dp, midIme + compatMid)

        val open = resolveRootInsets(
            topBarInset = 24.dp,
            bottomBarInset = 48.dp,
            imeBottomInset = fullIme,
            routeShowsDock = true,
            dockClearance = 96.dp,
        )
        assertFalse(open.dockVisible)
        assertEquals(0.dp, open.bottomDock)
        assertEquals(48.dp, open.bottomContent)
        assertEquals(300.dp, open.bottomContentWithIme)

        val compatOpen = compatibleBottomDockInset(routeShowsDock = true, bottomBarInset = 48.dp, imeBottomInset = fullIme, dockClearance = 96.dp)
        assertEquals(0.dp, compatOpen)
    }

    @Test
    fun `contrato raiz en ruta detalle expone bottomBar sin dock`() {
        val detail = resolveRootInsets(
            topBarInset = 32.dp,
            bottomBarInset = 24.dp,
            imeBottomInset = 0.dp,
            routeShowsDock = false,
            dockClearance = 96.dp,
        )

        assertFalse(detail.dockVisible)
        assertEquals(0.dp, detail.bottomDock)
        assertEquals(24.dp, detail.bottomContent)
        assertEquals(24.dp, detail.bottomContentWithIme)
        assertEquals(
            0.dp,
            compatibleBottomDockInset(routeShowsDock = false, bottomBarInset = 24.dp, imeBottomInset = 0.dp, dockClearance = 96.dp),
        )
    }

    @Test
    fun `RootInsetsHost consume el eje horizontal una sola vez sin duplicar en hojas`() {
        var observedRoot: RootInsets? = null
        var observedCompat: Dp? = null

        compose.setContent {
            BusDonostiaTheme {
                CompositionLocalProvider(
                    LocalReducedMotion provides true,
                    LocalDensity provides Density(1f),
                ) {
                    val horizontal = WindowInsets(left = 40.dp, right = 48.dp)
                    val bottom = WindowInsets(bottom = 24.dp)
                    RootInsetsHost(
                        routeShowsDock = true,
                        topChrome = WindowInsets(top = 28.dp),
                        horizontalChrome = horizontal,
                        bottomChrome = bottom,
                        imeInsets = WindowInsets(0.dp),
                        dock = { onMeasured ->
                            Box(
                                Modifier
                                    .testTag("dock")
                                    .fillMaxWidth()
                                    .height(80.dp),
                            )
                            onMeasured(80.dp)
                        },
                    ) {
                        observedRoot = LocalRootInsets.current
                        observedCompat = LocalBottomDockInset.current
                        // Simula una hoja heredada que aun aplica padding horizontal + inferior.
                        Box(
                            Modifier
                                .testTag("leaf-outer")
                                .fillMaxSize()
                                .windowInsetsPadding(WindowInsets(left = 40.dp, right = 48.dp, bottom = 24.dp)),
                        ) {
                            Box(Modifier.testTag("leaf-inner").fillMaxSize())
                        }
                    }
                }
            }
        }

        val outerBounds = compose.onNodeWithTag("leaf-outer").getBoundsInRoot()
        val innerBounds = compose.onNodeWithTag("leaf-inner").getBoundsInRoot()
        assertEquals("El shell aplica el inset izquierdo una sola vez", 40.dp.value, outerBounds.left.value, 0.5f)
        assertEquals("La hoja no debe duplicar el inset izquierdo ya consumido por el shell", outerBounds.left.value, innerBounds.left.value, 0.5f)
        assertEquals("La hoja no debe duplicar el inset derecho ya consumido por el shell", outerBounds.right.value, innerBounds.right.value, 0.5f)
        assertEquals("El eje inferior sigue disponible para que lo consuma la hoja", outerBounds.bottom.value - 24.dp.value, innerBounds.bottom.value, 0.5f)
        assertTrue(observedRoot?.horizontalConsumedByShell == true)
        assertEquals(28.dp, observedRoot?.topBar)
        assertEquals(24.dp, observedRoot?.bottomBar)
        assertEquals(DesignTokens.bottomDockClearance + 24.dp, observedRoot?.bottomDock)
        assertEquals(DesignTokens.bottomDockClearance + 24.dp, observedCompat)
        compose.onNodeWithTag("dock").assertExists()
    }

    @Test
    fun `RootInsetsHost oculta dock al abrir teclado y actualiza LocalRootInsets`() {
        var imeHeight by mutableStateOf(0.dp)
        var observedRoot: RootInsets? = null

        compose.setContent {
            BusDonostiaTheme {
                CompositionLocalProvider(
                    LocalReducedMotion provides true,
                    LocalDensity provides Density(1f),
                ) {
                    RootInsetsHost(
                        routeShowsDock = true,
                        topChrome = WindowInsets(top = 24.dp),
                        horizontalChrome = WindowInsets(0.dp),
                        bottomChrome = WindowInsets(bottom = 24.dp),
                        imeInsets = WindowInsets(bottom = imeHeight),
                        dock = { _ ->
                            Box(Modifier.testTag("dock").fillMaxWidth().height(80.dp))
                        },
                    ) {
                        observedRoot = LocalRootInsets.current
                        Box(Modifier.fillMaxSize())
                    }
                }
            }
        }

        compose.onNodeWithTag("dock").assertExists()
        assertTrue(observedRoot?.dockVisible == true)

        imeHeight = 280.dp
        compose.waitForIdle()

        compose.onNodeWithTag("dock").assertDoesNotExist()
        assertFalse(observedRoot?.dockVisible == true)
        assertEquals(280.dp, observedRoot?.bottomContentWithIme)
    }

    @Test
    fun `StatusBarScrim solo se pinta cuando hay inset superior`() {
        var topInset by mutableStateOf(0.dp)

        compose.setContent {
            BusDonostiaTheme {
                CompositionLocalProvider(LocalDensity provides Density(1f)) {
                    StatusBarScrim(
                        modifier = Modifier.testTag("scrim"),
                        topInsets = WindowInsets(top = topInset),
                    )
                }
            }
        }

        compose.onNodeWithTag("scrim").assertDoesNotExist()

        topInset = 40.dp
        compose.waitForIdle()

        val bounds = compose.onNodeWithTag("scrim").getBoundsInRoot()
        assertEquals(46.dp.value, (bounds.bottom - bounds.top).value, 0.5f)
    }

    @Test
    fun `ScreenHeader respeta applyStatusBarPadding = false sin desplazar el titulo`() {
        compose.setContent {
            BusDonostiaTheme {
                CompositionLocalProvider(LocalDensity provides Density(1f)) {
                    ScreenHeader(title = "Inicio", applyStatusBarPadding = false)
                }
            }
        }

        val bounds = compose.onNodeWithText("Inicio").getBoundsInRoot()
        assertTrue("El titulo debe renderizarse dentro de la cabecera", bounds.bottom > bounds.top)
    }
}
