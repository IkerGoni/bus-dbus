package eus.busdonostia.app.ui.stopdetail

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import eus.busdonostia.app.R
import eus.busdonostia.app.domain.Arrival
import eus.busdonostia.app.domain.ArrivalRow
import eus.busdonostia.app.domain.ArrivalSource
import eus.busdonostia.app.domain.ArrivalsView
import eus.busdonostia.app.ui.RootInsetsHost
import eus.busdonostia.app.ui.components.LocalReducedMotion
import eus.busdonostia.app.ui.theme.BusDonostiaTheme
import eus.busdonostia.app.ui.theme.DesignTokens
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w480dp-h800dp-mdpi")
class StopDetailInsetsGeometryTest {
    @get:Rule
    val compose = createComposeRule()

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    @Test
    fun `CTA inferior despeja navegacion y cutout horizontal sin doble padding`() {
        val viewportWidth = 360.dp
        val viewportHeight = 720.dp
        val leftCutout = 32.dp
        val rightCutout = 40.dp
        val bottomInset = 48.dp
        var createdAlertStopId: String? = null

        compose.setContent {
            BusDonostiaTheme {
                CompositionLocalProvider(
                    LocalReducedMotion provides true,
                    LocalDensity provides Density(1f),
                ) {
                    Box(Modifier.size(width = viewportWidth, height = viewportHeight)) {
                        RootInsetsHost(
                            routeShowsDock = false,
                            topChrome = WindowInsets(top = 24.dp),
                            horizontalChrome = WindowInsets(left = leftCutout, right = rightCutout),
                            bottomChrome = WindowInsets(bottom = bottomInset),
                            imeInsets = WindowInsets(0.dp),
                            dock = {},
                        ) {
                            StopDetailContent(
                                state = sampleLiveState(rowCount = 3),
                                highlightLine = null,
                                sharedOrigin = null,
                                hasDirections = true,
                                onBack = {},
                                onOpenDirections = {},
                                onToggleStopStar = {},
                                onSelectLine = {},
                                onToggleFilteredLineStar = {},
                                onToggleArrivalStar = {},
                                onRefresh = {},
                                onCreateAlert = { stopId, _, _ -> createdAlertStopId = stopId },
                                bottomChrome = WindowInsets(bottom = bottomInset),
                            )
                        }
                    }
                }
            }
        }

        val ctaNode = compose.onNode(hasClickAction() and hasText(context.getString(R.string.stop_create_alert)))
        val ctaBounds = ctaNode.getBoundsInRoot()

        assertTrue(
            "El CTA debe quedar por encima de la barra inferior/cutout",
            ctaBounds.bottom <= viewportHeight - bottomInset,
        )
        assertEquals(
            "El CTA debe aplicar el inset inferior exactamente una vez sin doble padding",
            (viewportHeight - bottomInset - DesignTokens.spacingSm).value,
            ctaBounds.bottom.value,
            1.5f,
        )
        assertEquals(
            "El inset izquierdo del shell no debe duplicarse en el CTA",
            (leftCutout + DesignTokens.spacingLg).value,
            ctaBounds.left.value,
            1.5f,
        )
        assertEquals(
            "El inset derecho del shell no debe duplicarse en el CTA",
            (viewportWidth - rightCutout - DesignTokens.spacingLg).value,
            ctaBounds.right.value,
            1.5f,
        )

        ctaNode.performClick()
        assertEquals("1281", createdAlertStopId)
    }

    @Test
    fun `scroll de llegadas llega al final sobre el CTA sin doble padding ni solapamiento`() {
        val viewportWidth = 360.dp
        val viewportHeight = 560.dp
        val bottomInset = 48.dp
        val attributionSource = "OpenStreetMap"
        val attributionText = context.getString(R.string.osm_attribution, attributionSource)

        compose.setContent {
            BusDonostiaTheme {
                CompositionLocalProvider(
                    LocalReducedMotion provides true,
                    LocalDensity provides Density(1f),
                ) {
                    Box(Modifier.size(width = viewportWidth, height = viewportHeight)) {
                        RootInsetsHost(
                            routeShowsDock = false,
                            topChrome = WindowInsets(top = 24.dp),
                            horizontalChrome = WindowInsets(0.dp),
                            bottomChrome = WindowInsets(bottom = bottomInset),
                            imeInsets = WindowInsets(0.dp),
                            dock = {},
                        ) {
                            StopDetailContent(
                                state = sampleLiveState(rowCount = 12, attribution = attributionSource),
                                highlightLine = null,
                                sharedOrigin = null,
                                hasDirections = true,
                                onBack = {},
                                onOpenDirections = {},
                                onToggleStopStar = {},
                                onSelectLine = {},
                                onToggleFilteredLineStar = {},
                                onToggleArrivalStar = {},
                                onRefresh = {},
                                onCreateAlert = { _, _, _ -> },
                                bottomChrome = WindowInsets(bottom = bottomInset),
                            )
                        }
                    }
                }
            }
        }

        val listNode = compose.onNode(hasScrollToNodeAction())
        listNode.performScrollToNode(hasText(attributionText))
        listNode.performTouchInput { swipeUp() }
        compose.waitForIdle()

        val attributionBounds = compose.onNodeWithText(attributionText).getBoundsInRoot()
        val ctaBounds = compose.onNode(hasClickAction() and hasText(context.getString(R.string.stop_create_alert))).getBoundsInRoot()
        val ctaDividerTop = ctaBounds.top - DesignTokens.spacingSm - 1.dp
        val gapToCta = ctaDividerTop - attributionBounds.bottom

        assertTrue(
            "El último ítem desplazable debe quedar completo encima del dock CTA",
            attributionBounds.bottom <= ctaDividerTop + 1.dp,
        )
        assertEquals(
            "LazyColumn debe conservar solo su contentPadding sin duplicar el inset inferior sobre el CTA fijo",
            (DesignTokens.spacingLg + DesignTokens.spacingMd).value,
            gapToCta.value,
            4f,
        )
    }

    @Test
    fun `estado vacio queda visible encima del CTA y el CTA despeja navegacion`() {
        val viewportWidth = 360.dp
        val viewportHeight = 640.dp
        val bottomInset = 48.dp

        compose.setContent {
            BusDonostiaTheme {
                CompositionLocalProvider(
                    LocalReducedMotion provides true,
                    LocalDensity provides Density(1f),
                ) {
                    Box(Modifier.size(width = viewportWidth, height = viewportHeight)) {
                        RootInsetsHost(
                            routeShowsDock = false,
                            topChrome = WindowInsets(top = 24.dp),
                            horizontalChrome = WindowInsets(0.dp),
                            bottomChrome = WindowInsets(bottom = bottomInset),
                            imeInsets = WindowInsets(0.dp),
                            dock = {},
                        ) {
                            StopDetailContent(
                                state = StopDetailUiState(
                                    stopId = "1281",
                                    name = "Boulevard 15",
                                    lineIds = listOf("5", "28"),
                                    view = ArrivalsView.Empty(notice = "Desvío por obras"),
                                ),
                                highlightLine = null,
                                sharedOrigin = null,
                                hasDirections = false,
                                onBack = {},
                                onOpenDirections = {},
                                onToggleStopStar = {},
                                onSelectLine = {},
                                onToggleFilteredLineStar = {},
                                onToggleArrivalStar = {},
                                onRefresh = {},
                                onCreateAlert = { _, _, _ -> },
                            )
                        }
                    }
                }
            }
        }

        val emptyTitleBounds = compose.onNodeWithText(context.getString(R.string.stop_empty_title)).getBoundsInRoot()
        val ctaBounds = compose.onNode(hasClickAction() and hasText(context.getString(R.string.stop_create_alert))).getBoundsInRoot()
        val ctaDividerTop = ctaBounds.top - DesignTokens.spacingSm - 1.dp

        assertTrue("El estado vacío debe quedar encima del dock CTA", emptyTitleBounds.bottom <= ctaDividerTop)
        assertTrue("El CTA debe despejar la barra inferior", ctaBounds.bottom <= viewportHeight - bottomInset)
    }

    @Test
    fun `estado error en pantalla compacta permite desplazar Reintentar sobre CTA sin corte`() {
        val viewportWidth = 360.dp
        val viewportHeight = 380.dp
        val bottomInset = 48.dp
        var retried = false

        compose.setContent {
            BusDonostiaTheme {
                CompositionLocalProvider(
                    LocalReducedMotion provides true,
                    LocalDensity provides Density(1f),
                ) {
                    Box(Modifier.size(width = viewportWidth, height = viewportHeight)) {
                        RootInsetsHost(
                            routeShowsDock = false,
                            topChrome = WindowInsets(top = 24.dp),
                            horizontalChrome = WindowInsets(0.dp),
                            bottomChrome = WindowInsets(bottom = bottomInset),
                            imeInsets = WindowInsets(0.dp),
                            dock = {},
                        ) {
                            StopDetailContent(
                                state = StopDetailUiState(
                                    stopId = "1281",
                                    name = "Boulevard 15",
                                    lineIds = listOf("5", "28"),
                                    view = ArrivalsView.Error,
                                ),
                                highlightLine = null,
                                sharedOrigin = null,
                                hasDirections = false,
                                onBack = {},
                                onOpenDirections = {},
                                onToggleStopStar = {},
                                onSelectLine = {},
                                onToggleFilteredLineStar = {},
                                onToggleArrivalStar = {},
                                onRefresh = { retried = true },
                                onCreateAlert = { _, _, _ -> },
                            )
                        }
                    }
                }
            }
        }

        val retryMatcher = hasClickAction() and hasText(context.getString(R.string.retry))
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(retryMatcher)
        compose.waitForIdle()

        val retryBounds = compose.onNode(retryMatcher).getBoundsInRoot()
        val ctaBounds = compose.onNode(hasClickAction() and hasText(context.getString(R.string.stop_create_alert))).getBoundsInRoot()
        val ctaDividerTop = ctaBounds.top - DesignTokens.spacingSm - 1.dp

        assertTrue("El botón Reintentar debe quedar completo sobre el CTA", retryBounds.bottom <= ctaDividerTop + 1.dp)
        assertTrue("El CTA debe despejar la barra inferior/cutout", ctaBounds.bottom <= viewportHeight - bottomInset)

        compose.onNode(retryMatcher).performClick()
        assertTrue("Reintentar debe disparar onRefresh", retried)
    }

    @Test
    fun `estado notFound despeja navegacion en retrato y con scroll edge-to-edge en altura compacta`() {
        val viewportWidth = 480.dp
        val viewportHeight = 300.dp
        val bottomInset = 48.dp
        var backed = false

        compose.setContent {
            BusDonostiaTheme {
                CompositionLocalProvider(
                    LocalReducedMotion provides true,
                    LocalDensity provides Density(1f),
                ) {
                    Box(Modifier.size(width = viewportWidth, height = viewportHeight)) {
                        RootInsetsHost(
                            routeShowsDock = false,
                            topChrome = WindowInsets(top = 24.dp),
                            horizontalChrome = WindowInsets(0.dp),
                            bottomChrome = WindowInsets(bottom = bottomInset),
                            imeInsets = WindowInsets(0.dp),
                            dock = {},
                        ) {
                            StopDetailContent(
                                state = StopDetailUiState(
                                    stopId = "9999",
                                    notFound = true,
                                ),
                                highlightLine = null,
                                sharedOrigin = null,
                                hasDirections = false,
                                onBack = { backed = true },
                                onOpenDirections = {},
                                onToggleStopStar = {},
                                onSelectLine = {},
                                onToggleFilteredLineStar = {},
                                onToggleArrivalStar = {},
                                onRefresh = {},
                                onCreateAlert = { _, _, _ -> },
                                bottomChrome = WindowInsets(bottom = bottomInset),
                            )
                        }
                    }
                }
            }
        }

        val scroller = compose.onNode(hasScrollAction())
        repeat(3) {
            scroller.performTouchInput { swipeUp() }
        }
        compose.waitForIdle()

        val backButton = compose.onNode(hasClickAction() and hasText(context.getString(R.string.back)))
        val backBounds = backButton.getBoundsInRoot()

        assertTrue(
            "En notFound el botón Volver debe quedar encima de la barra inferior/cutout tras desplazar al final",
            backBounds.bottom <= viewportHeight - bottomInset,
        )
        assertEquals(
            "notFound debe aplicar el inset inferior una sola vez sin doble padding",
            (viewportHeight - bottomInset - DesignTokens.spacingLg).value,
            backBounds.bottom.value,
            2f,
        )
        compose.onNodeWithText(context.getString(R.string.stop_create_alert)).assertDoesNotExist()
        compose.onNodeWithText("9999", substring = true).assertDoesNotExist()

        backButton.performClick()
        assertTrue("El botón Volver en notFound debe disparar onBack", backed)
    }

    @Test
    fun `estado notFound en retrato queda centrado sobre la barra inferior sin requerir scroll`() {
        val viewportWidth = 360.dp
        val viewportHeight = 720.dp
        val bottomInset = 48.dp

        compose.setContent {
            BusDonostiaTheme {
                CompositionLocalProvider(
                    LocalReducedMotion provides true,
                    LocalDensity provides Density(1f),
                ) {
                    Box(Modifier.size(width = viewportWidth, height = viewportHeight)) {
                        RootInsetsHost(
                            routeShowsDock = false,
                            topChrome = WindowInsets(top = 24.dp),
                            horizontalChrome = WindowInsets(0.dp),
                            bottomChrome = WindowInsets(bottom = bottomInset),
                            imeInsets = WindowInsets(0.dp),
                            dock = {},
                        ) {
                            StopDetailContent(
                                state = StopDetailUiState(
                                    stopId = "9999",
                                    notFound = true,
                                ),
                                highlightLine = null,
                                sharedOrigin = null,
                                hasDirections = false,
                                onBack = {},
                                onOpenDirections = {},
                                onToggleStopStar = {},
                                onSelectLine = {},
                                onToggleFilteredLineStar = {},
                                onToggleArrivalStar = {},
                                onRefresh = {},
                                onCreateAlert = { _, _, _ -> },
                                bottomChrome = WindowInsets(bottom = bottomInset),
                            )
                        }
                    }
                }
            }
        }

        val backButton = compose.onNode(hasClickAction() and hasText(context.getString(R.string.back)))
        val backBounds = backButton.getBoundsInRoot()

        assertTrue(
            "En retrato notFound debe despejar la barra inferior sin scroll",
            backBounds.bottom <= viewportHeight - bottomInset,
        )
        compose.onNodeWithText(context.getString(R.string.stop_create_alert)).assertDoesNotExist()
    }

    @Test
    fun `bottomChrome con cutout inferior protege CTA aun sin RootInsetsHost`() {
        val viewportWidth = 360.dp
        val viewportHeight = 640.dp
        val bottomCutout = 36.dp

        compose.setContent {
            BusDonostiaTheme {
                CompositionLocalProvider(
                    LocalReducedMotion provides true,
                    LocalDensity provides Density(1f),
                ) {
                    Box(Modifier.size(width = viewportWidth, height = viewportHeight)) {
                        StopDetailContent(
                            state = sampleLiveState(rowCount = 2),
                            highlightLine = null,
                            sharedOrigin = null,
                            hasDirections = false,
                            onBack = {},
                            onOpenDirections = {},
                            onToggleStopStar = {},
                            onSelectLine = {},
                            onToggleFilteredLineStar = {},
                            onToggleArrivalStar = {},
                            onRefresh = {},
                            onCreateAlert = { _, _, _ -> },
                            bottomChrome = WindowInsets(bottom = bottomCutout),
                        )
                    }
                }
            }
        }

        val ctaBounds = compose.onNode(hasClickAction() and hasText(context.getString(R.string.stop_create_alert))).getBoundsInRoot()
        assertEquals(
            "El CTA debe respetar bottomSystemChromeInsets (barra + cutout) exactamente una vez",
            (viewportHeight - bottomCutout - DesignTokens.spacingSm).value,
            ctaBounds.bottom.value,
            1.5f,
        )
    }

    private fun sampleLiveState(
        rowCount: Int,
        attribution: String? = null,
    ): StopDetailUiState {
        val now = 1_700_000_000_000L
        val arrivals = List(rowCount) { index ->
            val minutes = index * 3 + 2
            Arrival(
                lineId = if (index % 2 == 0) "28" else "5",
                internalLineId = if (index % 2 == 0) "32" else "5",
                destination = "Destino ${index + 1}",
                minutesAtFetch = minutes,
                clockTime = "10:${(10 + minutes).toString().padStart(2, '0')}",
                source = if (index == 0) ArrivalSource.LIVE else ArrivalSource.SCHEDULED,
                fetchedAtMs = now,
                colorArgb = null,
            )
        }
        return StopDetailUiState(
            stopId = "1281",
            name = "Boulevard 15",
            lat = 43.32,
            lon = -1.98,
            lineIds = listOf("5", "28"),
            view = ArrivalsView.Live(arrivals, notice = null, fetchedAtMs = now),
            rows = arrivals.mapIndexed { index, arrival -> ArrivalRow("row-$index", arrival, arrival.minutesAtFetch) },
            coordinatesAttribution = attribution,
        )
    }
}
