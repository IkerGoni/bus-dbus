package eus.busdonostia.app.ui

import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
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
import eus.busdonostia.app.ui.theme.MotionTokens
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
    val compose = createAndroidComposeRule<ComponentActivity>()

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
            compatibleBottomDockInset(routeShowsDock = true, bottomBarInset = 48.dp, dockClearance = 96.dp),
        )
    }

    @Test
    fun `contrato raiz con teclado abierto oculta dock en LocalRootInsets y preserva compat previa en LocalBottomDockInset`() {
        val open = resolveRootInsets(
            topBarInset = 24.dp,
            bottomBarInset = 48.dp,
            imeBottomInset = 300.dp,
            routeShowsDock = true,
            dockClearance = 96.dp,
        )
        assertFalse(open.dockVisible)
        assertEquals(0.dp, open.bottomDock)
        assertEquals(48.dp, open.bottomContent)
        assertEquals(300.dp, open.bottomContentWithIme)

        // El puente compatible no descuenta IME para no romper consumidores hoja sin imePadding().
        val compat = compatibleBottomDockInset(routeShowsDock = true, bottomBarInset = 48.dp, dockClearance = 96.dp)
        assertEquals(144.dp, compat)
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
            compatibleBottomDockInset(routeShowsDock = false, bottomBarInset = 24.dp, dockClearance = 96.dp),
        )
    }

    @Test
    fun `dock medido por encima del minimo amplia clearance y mantiene el contenido por encima del dock`() {
        var observedRoot: RootInsets? = null
        var observedCompat: Dp? = null
        val tallDockHeight = DesignTokens.bottomDockClearance + 28.dp
        val navBottom = 24.dp

        compose.setContent {
            BusDonostiaTheme {
                CompositionLocalProvider(
                    LocalReducedMotion provides true,
                    LocalDensity provides Density(1f),
                ) {
                    val density = LocalDensity.current
                    val bottomChrome = WindowInsets(bottom = navBottom)
                    RootInsetsHost(
                        modifier = Modifier.testTag("root"),
                        routeShowsDock = true,
                        topChrome = WindowInsets(top = 24.dp),
                        horizontalChrome = WindowInsets(0.dp),
                        bottomChrome = bottomChrome,
                        imeInsets = WindowInsets(0.dp),
                        dock = { onMeasured ->
                            Box(
                                Modifier
                                    .windowInsetsPadding(bottomChrome)
                                    .onSizeChanged { onMeasured(with(density) { it.height.toDp() }) }
                                    .testTag("tall-dock")
                                    .fillMaxWidth()
                                    .height(tallDockHeight),
                            )
                        },
                    ) {
                        val rootInsets = LocalRootInsets.current
                        observedRoot = rootInsets
                        observedCompat = LocalBottomDockInset.current
                        Box(
                            Modifier
                                .fillMaxSize()
                                .padding(bottom = rootInsets.bottomContent)
                                .testTag("content"),
                        )
                    }
                }
            }
        }
        compose.waitForIdle()

        val expectedClearance = tallDockHeight + navBottom
        assertEquals(expectedClearance, observedRoot?.bottomDock)
        assertEquals(expectedClearance, observedRoot?.bottomContent)
        assertEquals(expectedClearance, observedCompat)

        val dockBounds = compose.onNodeWithTag("tall-dock").getBoundsInRoot()
        val contentBounds = compose.onNodeWithTag("content").getBoundsInRoot()
        assertTrue(
            "El contenido (${contentBounds.bottom}) no debe solaparse con un dock alto (${dockBounds.top})",
            contentBounds.bottom <= dockBounds.top,
        )
    }

    @Test
    fun `RootInsetsHost posiciona cabecera y contenido sin duplicar horizontal y reacciona al IME`() {
        var imeHeight by mutableStateOf(0.dp)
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
                        modifier = Modifier.testTag("root"),
                        routeShowsDock = true,
                        topChrome = WindowInsets(top = 28.dp),
                        horizontalChrome = horizontal,
                        bottomChrome = bottom,
                        imeInsets = WindowInsets(bottom = imeHeight),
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
                        val rootInsets = LocalRootInsets.current
                        observedRoot = rootInsets
                        observedCompat = LocalBottomDockInset.current
                        Column(Modifier.fillMaxSize()) {
                            ScreenHeader(
                                title = "Paradas",
                                applyStatusBarPadding = false,
                                modifier = Modifier.testTag("header"),
                            )
                            Box(
                                Modifier
                                    .weight(1f)
                                    .fillMaxWidth()
                                    .padding(bottom = rootInsets.bottomContentWithIme)
                                    .testTag("body"),
                            ) {
                                // Hoja heredada con padding horizontal + inferior: solo debe aplicarse el inferior.
                                Box(
                                    Modifier
                                        .fillMaxSize()
                                        .windowInsetsPadding(WindowInsets(left = 40.dp, right = 48.dp, bottom = 24.dp)),
                                ) {
                                    Box(Modifier.testTag("leaf-inner").fillMaxSize())
                                }
                            }
                        }
                    }
                }
            }
        }
        compose.waitForIdle()

        val rootBounds = compose.onNodeWithTag("root").getBoundsInRoot()
        val headerBounds = compose.onNodeWithTag("header").getBoundsInRoot()
        val bodyBounds = compose.onNodeWithTag("body").getBoundsInRoot()
        val leafInnerBounds = compose.onNodeWithTag("leaf-inner").getBoundsInRoot()

        assertEquals(40.dp.value, headerBounds.left.value, 0.5f)
        assertEquals(rootBounds.right.value - 48.dp.value, headerBounds.right.value, 0.5f)
        assertEquals("La hoja no debe duplicar el inset izquierdo", 40.dp.value, leafInnerBounds.left.value, 0.5f)
        assertEquals("La hoja no debe duplicar el inset derecho", rootBounds.right.value - 48.dp.value, leafInnerBounds.right.value, 0.5f)
        assertEquals("La hoja conserva su eje inferior libre", bodyBounds.bottom.value - 24.dp.value, leafInnerBounds.bottom.value, 0.5f)

        val expectedDockClearance = DesignTokens.bottomDockClearance + 24.dp
        assertEquals(rootBounds.bottom.value - expectedDockClearance.value, bodyBounds.bottom.value, 0.5f)
        assertEquals(expectedDockClearance, observedCompat)
        compose.onNodeWithTag("dock").assertExists()

        imeHeight = 280.dp
        compose.waitForIdle()

        val bodyBoundsWithIme = compose.onNodeWithTag("body").getBoundsInRoot()
        compose.onNodeWithTag("dock").assertDoesNotExist()
        assertFalse(observedRoot?.dockVisible == true)
        assertEquals(280.dp, observedRoot?.bottomContentWithIme)
        assertEquals(
            "El cuerpo debe subir exactamente hasta el borde superior del IME",
            rootBounds.bottom.value - 280.dp.value,
            bodyBoundsWithIme.bottom.value,
            0.5f,
        )
        assertEquals(
            "LocalBottomDockInset mantiene compatibilidad previa mientras existan consumidores sin IME",
            expectedDockClearance,
            observedCompat,
        )
    }

    @Test
    fun `ScreenHeader aplica displayCutout superior cuando supera statusBars`() {
        compose.setContent {
            BusDonostiaTheme {
                CompositionLocalProvider(LocalDensity provides Density(1f)) {
                    Column(Modifier.fillMaxSize()) {
                        ScreenHeader(
                            title = "Con cutout",
                            applyStatusBarPadding = true,
                            modifier = Modifier.testTag("header-cutout"),
                        )
                        ScreenHeader(
                            title = "Sin inset",
                            applyStatusBarPadding = false,
                            modifier = Modifier.testTag("header-plain"),
                        )
                    }
                }
            }
        }
        compose.waitForIdle()

        val insetsWithCutout = WindowInsetsCompat.Builder()
            .setInsets(WindowInsetsCompat.Type.statusBars(), Insets.of(0, 24, 0, 0))
            .setInsets(WindowInsetsCompat.Type.displayCutout(), Insets.of(0, 52, 0, 0))
            .build()
        compose.runOnUiThread {
            val contentRoot = compose.activity.findViewById<ViewGroup>(android.R.id.content)
            ViewCompat.dispatchApplyWindowInsets(contentRoot, insetsWithCutout)
        }
        compose.waitForIdle()

        val cutoutHeaderBounds = compose.onNodeWithTag("header-cutout").getBoundsInRoot()
        val plainHeaderBounds = compose.onNodeWithTag("header-plain").getBoundsInRoot()
        val cutoutTitleBounds = compose.onNodeWithText("Con cutout").getBoundsInRoot()

        val extraTop = (cutoutHeaderBounds.bottom - cutoutHeaderBounds.top) - (plainHeaderBounds.bottom - plainHeaderBounds.top)
        assertEquals("ScreenHeader debe reservar el mayor entre statusBars (24) y displayCutout (52)", 52.dp.value, extraTop.value, 1f)
        assertTrue("El titulo debe quedar por debajo del cutout de 52 dp", cutoutTitleBounds.top.value >= 52f)
    }

    @Test
    fun `StatusBarScrim usa MotionTokens y solo se pinta cuando hay inset superior`() {
        assertEquals(1.15f, MotionTokens.StatusBarScrim.HEIGHT_MULTIPLIER, 0f)
        assertEquals(0.92f, MotionTokens.StatusBarScrim.TOP_ALPHA, 0f)
        assertEquals(0.55f, MotionTokens.StatusBarScrim.MID_ALPHA, 0f)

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
        assertEquals(40f * MotionTokens.StatusBarScrim.HEIGHT_MULTIPLIER, (bounds.bottom - bounds.top).value, 0.5f)
    }
}
