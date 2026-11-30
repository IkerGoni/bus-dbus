package eus.busdonostia.app.ui

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.test.core.app.ApplicationProvider
import eus.busdonostia.app.R
import eus.busdonostia.app.domain.Arrival
import eus.busdonostia.app.domain.ArrivalRow
import eus.busdonostia.app.domain.ArrivalSource
import eus.busdonostia.app.domain.ArrivalsView
import eus.busdonostia.app.domain.CatalogItinerary
import eus.busdonostia.app.domain.CatalogLine
import eus.busdonostia.app.domain.CatalogStop
import eus.busdonostia.app.ui.components.LocalReducedMotion
import eus.busdonostia.app.ui.home.FavoriteStopCard
import eus.busdonostia.app.ui.home.HomeContent
import eus.busdonostia.app.ui.home.HomeUiState
import eus.busdonostia.app.ui.lines.ItineraryStop
import eus.busdonostia.app.ui.lines.LineDetailContentView
import eus.busdonostia.app.ui.lines.LineDetailUiState
import eus.busdonostia.app.ui.lines.LineRow
import eus.busdonostia.app.ui.lines.LinesContentView
import eus.busdonostia.app.ui.lines.LinesFilter
import eus.busdonostia.app.ui.lines.LinesUiState
import eus.busdonostia.app.ui.stops.LocationState
import eus.busdonostia.app.ui.stops.StopRow
import eus.busdonostia.app.ui.stops.StopsContentView
import eus.busdonostia.app.ui.stops.StopsTab
import eus.busdonostia.app.ui.stops.StopsUiState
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
class DiscoveryInsetsGeometryTest {
    @get:Rule
    val compose = createComposeRule()

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    private val hasVerticalScroll = SemanticsMatcher("hasVerticalScroll") {
        SemanticsProperties.VerticalScrollAxisRange in it.config
    }

    @Composable
    private fun InsetViewport(
        width: Dp = 360.dp,
        height: Dp = 800.dp,
        routeShowsDock: Boolean = true,
        topInset: Dp = 24.dp,
        leftInset: Dp = 0.dp,
        rightInset: Dp = 0.dp,
        bottomInset: Dp = 48.dp,
        imeInset: Dp = 0.dp,
        content: @Composable () -> Unit,
    ) {
        BusDonostiaTheme {
            CompositionLocalProvider(
                LocalReducedMotion provides true,
                LocalDensity provides Density(1f),
            ) {
                Box(Modifier.size(width = width, height = height)) {
                    RootInsetsHost(
                        routeShowsDock = routeShowsDock,
                        topChrome = WindowInsets(top = topInset),
                        horizontalChrome = WindowInsets(left = leftInset, right = rightInset),
                        bottomChrome = WindowInsets(bottom = bottomInset),
                        imeInsets = WindowInsets(bottom = imeInset),
                        dock = { onMeasured ->
                            Box(
                                Modifier
                                    .testTag("test-dock")
                                    .fillMaxWidth()
                                    .height(DesignTokens.bottomDockClearance),
                            )
                            onMeasured(DesignTokens.bottomDockClearance)
                        },
                        content = content,
                    )
                }
            }
        }
    }

    @Test
    fun `Inicio vacio mantiene CTAs sobre dock y sobre IME incluso con consulta vacia`() {
        val viewportHeight = 800.dp
        val bottomBar = 48.dp
        val dockTotal = DesignTokens.bottomDockClearance + bottomBar
        var imeHeight by mutableStateOf(0.dp)

        compose.setContent {
            InsetViewport(
                height = viewportHeight,
                bottomInset = bottomBar,
                imeInset = imeHeight,
            ) {
                HomeContent(
                    state = HomeUiState(catalogReady = true, alertsLoaded = true, query = ""),
                    snackbar = remember { SnackbarHostState() },
                    onNavigate = {},
                    onOpenStop = { _, _, _ -> },
                    onOpenLine = {},
                    onOpenSettings = {},
                    onQueryChange = {},
                    onRefresh = {},
                    onPause = {},
                    onUnstar = {},
                )
            }
        }

        val nearbyLabel = context.getString(R.string.home_cta_nearby)
        val linesLabel = context.getString(R.string.home_cta_lines)

        compose.onNodeWithTag("test-dock").assertExists()
        val linesClosed = compose.onNodeWithText(linesLabel).getBoundsInRoot()
        assertTrue(
            "Con teclado cerrado el segundo CTA debe quedar sobre el dock (${linesClosed.bottom} <= ${viewportHeight - dockTotal})",
            linesClosed.bottom <= viewportHeight - dockTotal,
        )

        imeHeight = 280.dp
        compose.waitForIdle()

        compose.onNodeWithTag("test-dock").assertDoesNotExist()
        val nearbyOpen = compose.onNodeWithText(nearbyLabel).getBoundsInRoot()
        val linesOpen = compose.onNodeWithText(linesLabel).getBoundsInRoot()
        val imeTop = viewportHeight - imeHeight
        assertTrue(
            "Con consulta vacia e IME abierto el CTA primario debe quedar sobre el IME (${nearbyOpen.bottom} <= $imeTop)",
            nearbyOpen.bottom <= imeTop,
        )
        assertTrue(
            "Con consulta vacia e IME abierto el CTA secundario debe quedar sobre el IME (${linesOpen.bottom} <= $imeTop)",
            linesOpen.bottom <= imeTop,
        )
    }

    @Test
    fun `Inicio vacio en pantalla compacta con IME abierto mantiene foco y desplaza ambos CTAs completos sobre el teclado`() {
        val viewportHeight = 360.dp
        val imeHeight = 260.dp
        val imeTop = viewportHeight - imeHeight

        compose.setContent {
            InsetViewport(
                height = viewportHeight,
                topInset = 24.dp,
                bottomInset = 48.dp,
                imeInset = imeHeight,
            ) {
                HomeContent(
                    state = HomeUiState(catalogReady = true, alertsLoaded = true, query = ""),
                    snackbar = remember { SnackbarHostState() },
                    onNavigate = {},
                    onOpenStop = { _, _, _ -> },
                    onOpenLine = {},
                    onOpenSettings = {},
                    onQueryChange = {},
                    onRefresh = {},
                    onPause = {},
                    onUnstar = {},
                )
            }
        }

        val searchField = compose.onNode(hasSetTextAction())
        searchField.performClick()
        searchField.assertIsFocused()

        val density = Density(1f)
        val nearbyLabel = context.getString(R.string.home_cta_nearby)
        val linesLabel = context.getString(R.string.home_cta_lines)

        listOf(nearbyLabel, linesLabel).forEach { label ->
            val button = compose.onNode(hasClickAction() and hasText(label))
            button.performScrollTo()
            compose.waitForIdle()

            val bounds = button.getBoundsInRoot()
            val measuredHeight = with(density) { button.fetchSemanticsNode().size.height.toDp() }
            assertTrue(
                "El CTA '$label' debe empezar dentro del viewport visible (${bounds.top} >= 0.dp)",
                bounds.top >= 0.dp,
            )
            assertTrue(
                "El CTA '$label' debe quedar integro sobre el IME (${bounds.bottom} <= $imeTop)",
                bounds.bottom <= imeTop,
            )
            assertEquals(
                "El CTA '$label' no debe recortarse en getBoundsInRoot()",
                measuredHeight.value,
                bounds.height.value,
                0.5f,
            )
        }

        // El buscador sigue compuesto en el arbol no-lazy y conserva el foco al hacer scroll.
        searchField.assertIsFocused()
        searchField.performScrollTo()
        compose.waitForIdle()
        val searchBounds = searchField.getBoundsInRoot()
        assertTrue("El buscador debe quedar dentro de [0, imeTop] tras volver arriba", searchBounds.top >= 0.dp && searchBounds.bottom <= imeTop)
    }

    @Test
    fun `Inicio resultados con IME en viewport compacto compacta cabecera y conserva altura positiva en LazyColumn`() {
        val viewportHeight = 360.dp
        val imeHeight = 260.dp
        val imeTop = viewportHeight - imeHeight
        val stops = (1..8).map { idx ->
            CatalogStop(
                cod = "cs$idx",
                desc = "Parada Compacta $idx",
                lines = listOf("28"),
                destinations = listOf("Centro"),
            )
        }

        compose.setContent {
            InsetViewport(
                height = viewportHeight,
                topInset = 24.dp,
                bottomInset = 48.dp,
                imeInset = imeHeight,
            ) {
                HomeContent(
                    state = HomeUiState(
                        catalogReady = true,
                        alertsLoaded = true,
                        query = "Parada",
                        stopResults = stops,
                    ),
                    snackbar = remember { SnackbarHostState() },
                    onNavigate = {},
                    onOpenStop = { _, _, _ -> },
                    onOpenLine = {},
                    onOpenSettings = {},
                    onQueryChange = {},
                    onRefresh = {},
                    onPause = {},
                    onUnstar = {},
                )
            }
        }

        compose.onNodeWithText(context.getString(R.string.app_name)).assertDoesNotExist()
        val searchField = compose.onNode(hasSetTextAction())
        searchField.performClick()
        searchField.assertIsFocused()

        val listBounds = compose.onNode(hasVerticalScroll).getBoundsInRoot()
        assertEquals(
            "El LazyColumn en modo compacto debe seguir siendo edge-to-edge",
            viewportHeight.value,
            listBounds.bottom.value,
            1f,
        )
        assertTrue(
            "El LazyColumn debe conservar altura visible positiva por encima del IME (${listBounds.top} < $imeTop)",
            listBounds.top < imeTop,
        )
    }

    @Test
    fun `Paradas y Lineas vacios en viewport compacto con IME mantienen foco y desplazan CTAs completos sobre el teclado`() {
        val viewportHeight = 360.dp
        val imeHeight = 260.dp
        val imeTop = viewportHeight - imeHeight
        val density = Density(1f)
        var showLines by mutableStateOf(false)

        compose.setContent {
            InsetViewport(
                height = viewportHeight,
                topInset = 24.dp,
                bottomInset = 48.dp,
                imeInset = imeHeight,
            ) {
                if (!showLines) {
                    StopsContentView(
                        state = StopsUiState(
                            catalogReady = true,
                            query = "",
                            tab = StopsTab.FAVORITES,
                            rows = emptyList(),
                        ),
                        onQueryChange = {},
                        onTabChange = {},
                        onRefreshLocation = {},
                        onOpenStop = { _, _, _ -> },
                        onToggleStar = {},
                        onAskLocation = {},
                        onRetryLocation = {},
                    )
                } else {
                    LinesContentView(
                        state = LinesUiState(
                            catalogReady = true,
                            query = "",
                            filter = LinesFilter.FAVORITES,
                            rows = emptyList(),
                        ),
                        onQueryChange = {},
                        onFilterChange = {},
                        onOpenLine = {},
                        onToggleStar = {},
                    )
                }
            }
        }

        val stopsSearch = compose.onNode(hasSetTextAction())
        stopsSearch.performClick()
        stopsSearch.assertIsFocused()

        val stopsCta = compose.onNode(hasClickAction() and hasText(context.getString(R.string.home_cta_nearby)))
        stopsCta.performScrollTo()
        compose.waitForIdle()
        val stopsCtaBounds = stopsCta.getBoundsInRoot()
        val stopsMeasured = with(density) { stopsCta.fetchSemanticsNode().size.height.toDp() }
        assertTrue("El CTA de Paradas vacias debe quedar integro en [0, imeTop]", stopsCtaBounds.top >= 0.dp && stopsCtaBounds.bottom <= imeTop)
        assertEquals("El CTA de Paradas vacias no debe recortarse", stopsMeasured.value, stopsCtaBounds.height.value, 0.5f)
        stopsSearch.assertIsFocused()

        showLines = true
        compose.waitForIdle()

        val linesSearch = compose.onNode(hasSetTextAction())
        linesSearch.performClick()
        linesSearch.assertIsFocused()

        val linesCta = compose.onNode(hasClickAction() and hasText(context.getString(R.string.lines_show_all)))
        linesCta.performScrollTo()
        compose.waitForIdle()
        val linesCtaBounds = linesCta.getBoundsInRoot()
        val linesMeasured = with(density) { linesCta.fetchSemanticsNode().size.height.toDp() }
        assertTrue("El CTA de Lineas vacias debe quedar integro en [0, imeTop]", linesCtaBounds.top >= 0.dp && linesCtaBounds.bottom <= imeTop)
        assertEquals("El CTA de Lineas vacias no debe recortarse", linesMeasured.value, linesCtaBounds.height.value, 0.5f)
        linesSearch.assertIsFocused()
    }

    @Test
    fun `Inicio posiciona Snackbar sobre dock o IME sin sumar ambos insets`() {
        val viewportHeight = 800.dp
        val bottomBar = 48.dp
        val dockTotal = DesignTokens.bottomDockClearance + bottomBar
        var imeHeight by mutableStateOf(0.dp)
        val pausedText = context.getString(R.string.alert_paused)
        val undoText = context.getString(R.string.undo)

        compose.setContent {
            val snackbar = remember { SnackbarHostState() }
            LaunchedEffect(Unit) {
                snackbar.showSnackbar(pausedText, undoText, duration = SnackbarDuration.Indefinite)
            }
            InsetViewport(
                height = viewportHeight,
                bottomInset = bottomBar,
                imeInset = imeHeight,
            ) {
                HomeContent(
                    state = HomeUiState(catalogReady = true, alertsLoaded = true, query = ""),
                    snackbar = snackbar,
                    onNavigate = {},
                    onOpenStop = { _, _, _ -> },
                    onOpenLine = {},
                    onOpenSettings = {},
                    onQueryChange = {},
                    onRefresh = {},
                    onPause = {},
                    onUnstar = {},
                )
            }
        }

        compose.waitForIdle()
        val snackbarClosed = compose.onNodeWithText(pausedText).getBoundsInRoot()
        val expectedClosedBottom = viewportHeight - dockTotal - DesignTokens.spacingLg
        assertTrue(
            "Snackbar con teclado cerrado debe quedar sobre el dock (${snackbarClosed.bottom} <= $expectedClosedBottom)",
            snackbarClosed.bottom <= expectedClosedBottom + 1.dp,
        )
        assertTrue(
            "Snackbar con teclado cerrado no debe subir con doble padding (${snackbarClosed.bottom} >= ${expectedClosedBottom - 64.dp})",
            snackbarClosed.bottom >= expectedClosedBottom - 64.dp,
        )

        imeHeight = 300.dp
        compose.waitForIdle()

        val snackbarOpen = compose.onNodeWithText(pausedText).getBoundsInRoot()
        val expectedOpenBottom = viewportHeight - imeHeight - DesignTokens.spacingLg
        assertTrue(
            "Snackbar con IME abierto debe quedar por encima del IME (${snackbarOpen.bottom} <= $expectedOpenBottom)",
            snackbarOpen.bottom <= expectedOpenBottom + 1.dp,
        )
        assertTrue(
            "Snackbar con IME abierto no debe sumar dock + IME (${snackbarOpen.bottom} > ${expectedOpenBottom - DesignTokens.bottomDockClearance})",
            snackbarOpen.bottom > expectedOpenBottom - DesignTokens.bottomDockClearance,
        )
    }

    @Test
    fun `Inicio resultados de busqueda conserva scroll edge-to-edge y despeja IME sin duplicar dock`() {
        val viewportHeight = 800.dp
        val imeHeight = 280.dp
        val stops = (1..14).map { idx ->
            CatalogStop(
                cod = "s$idx",
                desc = "Parada Busqueda $idx",
                lines = listOf("28"),
                destinations = listOf("Centro"),
            )
        }

        compose.setContent {
            InsetViewport(
                height = viewportHeight,
                bottomInset = 48.dp,
                imeInset = imeHeight,
            ) {
                HomeContent(
                    state = HomeUiState(
                        catalogReady = true,
                        alertsLoaded = true,
                        query = "Parada",
                        stopResults = stops,
                    ),
                    snackbar = remember { SnackbarHostState() },
                    onNavigate = {},
                    onOpenStop = { _, _, _ -> },
                    onOpenLine = {},
                    onOpenSettings = {},
                    onQueryChange = {},
                    onRefresh = {},
                    onPause = {},
                    onUnstar = {},
                )
            }
        }

        val listBounds = compose.onNode(hasVerticalScroll).getBoundsInRoot()
        assertEquals(
            "El LazyColumn de resultados debe mantener viewport edge-to-edge sin recortar con imePadding",
            viewportHeight.value,
            listBounds.bottom.value,
            1f,
        )

        // Índice 0 es SectionLabel + 14 paradas -> último índice = 14
        compose.onNode(hasVerticalScroll).performScrollToIndex(stops.size)
        compose.waitForIdle()

        val lastItem = compose.onNodeWithText("Parada Busqueda 14").getBoundsInRoot()
        val expectedBottom = viewportHeight - imeHeight - DesignTokens.spacingLg
        assertEquals(
            "El ultimo resultado debe quedar exactamente sobre IME + spacingLg sin sumar dock",
            expectedBottom.value,
            lastItem.bottom.value,
            2f,
        )
    }

    @Test
    fun `Inicio con favoritas y consulta vacia despeja IME en scroll edge-to-edge`() {
        val viewportHeight = 800.dp
        val imeHeight = 280.dp
        val now = 1_700_000_000_000L
        val arrival = Arrival("28", "32", "Ospitaleak", 4, "10:15", ArrivalSource.LIVE, now, null)
        val favorites = (1..10).map { idx ->
            FavoriteStopCard(
                row = StopRow("fav$idx", "Favorita Inicio $idx", listOf("28"), starred = true),
                view = ArrivalsView.Live(listOf(arrival), null, now),
                arrivals = listOf(arrival),
                rows = listOf(ArrivalRow("r$idx", arrival, 4)),
            )
        }

        compose.setContent {
            InsetViewport(
                height = viewportHeight,
                bottomInset = 48.dp,
                imeInset = imeHeight,
            ) {
                HomeContent(
                    state = HomeUiState(
                        catalogReady = true,
                        alertsLoaded = true,
                        query = "",
                        favorites = favorites,
                    ),
                    snackbar = remember { SnackbarHostState() },
                    onNavigate = {},
                    onOpenStop = { _, _, _ -> },
                    onOpenLine = {},
                    onOpenSettings = {},
                    onQueryChange = {},
                    onRefresh = {},
                    onPause = {},
                    onUnstar = {},
                )
            }
        }

        val listBounds = compose.onNode(hasVerticalScroll).getBoundsInRoot()
        assertEquals(
            "La lista de favoritas en Inicio debe seguir siendo edge-to-edge",
            viewportHeight.value,
            listBounds.bottom.value,
            1f,
        )

        compose.onNode(hasVerticalScroll).performScrollToIndex(favorites.size)
        compose.waitForIdle()

        val lastTitle = compose.onNodeWithText("Favorita Inicio 10").getBoundsInRoot()
        assertTrue(
            "La ultima tarjeta favorita debe despejar el IME con consulta vacia (${lastTitle.bottom} <= ${viewportHeight - imeHeight})",
            lastTitle.bottom <= viewportHeight - imeHeight,
        )
    }

    @Test
    fun `Inicio error de catalogo y busqueda vacia despejan dock e IME`() {
        val viewportHeight = 800.dp
        val imeHeight = 280.dp
        val imeTop = viewportHeight - imeHeight
        var state by mutableStateOf(HomeUiState(catalogReady = false))

        compose.setContent {
            InsetViewport(
                height = viewportHeight,
                bottomInset = 48.dp,
                imeInset = imeHeight,
            ) {
                HomeContent(
                    state = state,
                    snackbar = remember { SnackbarHostState() },
                    onNavigate = {},
                    onOpenStop = { _, _, _ -> },
                    onOpenLine = {},
                    onOpenSettings = {},
                    onQueryChange = {},
                    onRefresh = {},
                    onPause = {},
                    onUnstar = {},
                )
            }
        }

        val errorBody = compose.onNodeWithText(context.getString(R.string.catalog_error_body)).getBoundsInRoot()
        assertTrue("El error de catalogo en Inicio debe quedar sobre el IME", errorBody.bottom <= imeTop)

        state = HomeUiState(catalogReady = true, alertsLoaded = true, query = "inexistente")
        compose.waitForIdle()

        val emptySearchBody = compose.onNodeWithText(context.getString(R.string.home_search_empty_body)).getBoundsInRoot()
        assertTrue("La busqueda vacia en Inicio debe quedar sobre el IME", emptySearchBody.bottom <= imeTop)
    }

    @Test
    fun `Paradas busqueda con resultados conserva edge-to-edge y despeja IME sin sumar dock`() {
        val viewportHeight = 800.dp
        val imeHeight = 280.dp
        val rows = (1..12).map { idx ->
            StopRow("st$idx", "Parada Lista $idx", listOf("5", "28"), starred = false)
        }

        compose.setContent {
            InsetViewport(
                height = viewportHeight,
                bottomInset = 48.dp,
                imeInset = imeHeight,
            ) {
                StopsContentView(
                    state = StopsUiState(
                        catalogReady = true,
                        query = "Parada",
                        rows = rows,
                    ),
                    onQueryChange = {},
                    onTabChange = {},
                    onRefreshLocation = {},
                    onOpenStop = { _, _, _ -> },
                    onToggleStar = {},
                    onAskLocation = {},
                    onRetryLocation = {},
                )
            }
        }

        val listBounds = compose.onNode(hasVerticalScroll).getBoundsInRoot()
        assertEquals(
            "StopList debe mantener viewport edge-to-edge sin imePadding",
            viewportHeight.value,
            listBounds.bottom.value,
            1f,
        )

        compose.onNode(hasVerticalScroll).performScrollToIndex(rows.size)
        compose.waitForIdle()

        val lastStop = compose.onNodeWithText("Parada Lista 12").getBoundsInRoot()
        val imeTop = viewportHeight - imeHeight
        assertTrue(
            "La ultima parada buscada debe despejar el IME (${lastStop.bottom} <= ${imeTop - DesignTokens.spacingLg})",
            lastStop.bottom <= imeTop - DesignTokens.spacingLg,
        )
        assertTrue(
            "La ultima parada buscada no debe tener doble padding dock + IME (${lastStop.bottom} > ${imeTop - DesignTokens.bottomDockClearance})",
            lastStop.bottom > imeTop - DesignTokens.bottomDockClearance,
        )
    }

    @Test
    fun `Paradas cubre error de catalogo, busqueda sin resultados y favoritas vacias sobre IME`() {
        val viewportHeight = 800.dp
        val imeHeight = 280.dp
        val imeTop = viewportHeight - imeHeight
        var state by mutableStateOf(StopsUiState(catalogReady = false))

        compose.setContent {
            InsetViewport(
                height = viewportHeight,
                bottomInset = 48.dp,
                imeInset = imeHeight,
            ) {
                StopsContentView(
                    state = state,
                    onQueryChange = {},
                    onTabChange = {},
                    onRefreshLocation = {},
                    onOpenStop = { _, _, _ -> },
                    onToggleStar = {},
                    onAskLocation = {},
                    onRetryLocation = {},
                )
            }
        }

        val catalogErr = compose.onNodeWithText(context.getString(R.string.catalog_error_body)).getBoundsInRoot()
        assertTrue("El error de catalogo en Paradas debe despejar el IME", catalogErr.bottom <= imeTop)

        state = StopsUiState(catalogReady = true, query = "nada", rows = emptyList())
        compose.waitForIdle()
        val noResults = compose.onNodeWithText(context.getString(R.string.stops_no_results_body)).getBoundsInRoot()
        assertTrue("La busqueda sin resultados en Paradas debe despejar el IME", noResults.bottom <= imeTop)

        state = StopsUiState(catalogReady = true, query = "", tab = StopsTab.FAVORITES, rows = emptyList())
        compose.waitForIdle()
        val cta = compose.onNodeWithText(context.getString(R.string.home_cta_nearby)).getBoundsInRoot()
        assertTrue("El CTA de favoritas vacias en Paradas debe despejar el IME", cta.bottom <= imeTop)

        state = StopsUiState(catalogReady = true, query = "", tab = StopsTab.RECENTS, rows = emptyList())
        compose.waitForIdle()
        val recentsCta = compose.onNodeWithText(context.getString(R.string.home_cta_nearby)).getBoundsInRoot()
        assertTrue("El CTA de recientes vacias en Paradas debe despejar el IME", recentsCta.bottom <= imeTop)
    }

    @Test
    fun `Lineas conserva scroll edge-to-edge y despeja IME sin doble padding en lista y vacios`() {
        val viewportHeight = 800.dp
        val imeHeight = 280.dp
        val imeTop = viewportHeight - imeHeight
        val lines = (1..14).map { idx ->
            LineRow(lineId = "$idx", destinations = listOf("Destino Linea $idx"), night = false, starred = false)
        }
        var state by mutableStateOf(
            LinesUiState(
                catalogReady = true,
                total = lines.size,
                rows = lines,
            ),
        )

        compose.setContent {
            InsetViewport(
                height = viewportHeight,
                bottomInset = 48.dp,
                imeInset = imeHeight,
            ) {
                LinesContentView(
                    state = state,
                    onQueryChange = {},
                    onFilterChange = {},
                    onOpenLine = {},
                    onToggleStar = {},
                )
            }
        }

        val listBounds = compose.onNode(hasVerticalScroll).getBoundsInRoot()
        assertEquals(
            "La lista de Lineas debe mantener viewport edge-to-edge sin imePadding",
            viewportHeight.value,
            listBounds.bottom.value,
            1f,
        )

        compose.onNode(hasVerticalScroll).performScrollToIndex(lines.lastIndex)
        compose.waitForIdle()

        val lastLine = compose.onNodeWithText("Destino Linea 14").getBoundsInRoot()
        assertTrue(
            "La ultima linea debe despejar el IME (${lastLine.bottom} <= ${imeTop - DesignTokens.spacingLg})",
            lastLine.bottom <= imeTop - DesignTokens.spacingLg,
        )
        assertTrue(
            "La ultima linea no debe sumar dock + IME (${lastLine.bottom} > ${imeTop - DesignTokens.bottomDockClearance})",
            lastLine.bottom > imeTop - DesignTokens.bottomDockClearance,
        )

        state = LinesUiState(catalogReady = false)
        compose.waitForIdle()
        val catalogErr = compose.onNodeWithText(context.getString(R.string.catalog_error_body)).getBoundsInRoot()
        assertTrue("El error de catalogo en Lineas debe despejar el IME", catalogErr.bottom <= imeTop)

        state = LinesUiState(catalogReady = true, query = "999", rows = emptyList())
        compose.waitForIdle()
        val searchEmpty = compose.onNodeWithText(context.getString(R.string.lines_no_results_body)).getBoundsInRoot()
        assertTrue("La busqueda vacia en Lineas debe despejar el IME", searchEmpty.bottom <= imeTop)

        state = LinesUiState(catalogReady = true, filter = LinesFilter.FAVORITES, rows = emptyList())
        compose.waitForIdle()
        val favCta = compose.onNodeWithText(context.getString(R.string.lines_show_all)).getBoundsInRoot()
        assertTrue("El CTA de favoritas vacias en Lineas debe despejar el IME", favCta.bottom <= imeTop)
    }

    @Test
    fun `Detalle de linea consume bottomContent sin recortar scroll edge-to-edge ni duplicar cutout horizontal`() {
        val viewportWidth = 480.dp
        val viewportHeight = 800.dp
        val leftCutout = 36.dp
        val rightCutout = 44.dp
        val bottomBar = 48.dp
        val stops = (1..18).map { idx -> ItineraryStop("stop-$idx", "Parada Itinerario $idx") }
        val line = CatalogLine("32", "28", listOf("Boulevard", "Ospitaleak"), stops.map { it.stopId })
        val itinerary = CatalogItinerary("it-1", "32", "28", "Ospitaleak", stops.map { it.stopId })

        var state by mutableStateOf(
            LineDetailUiState(
                catalogReady = true,
                line = line,
                itineraries = listOf(itinerary),
                selected = 0,
                stops = stops,
            ),
        )

        compose.setContent {
            InsetViewport(
                width = viewportWidth,
                height = viewportHeight,
                routeShowsDock = false,
                leftInset = leftCutout,
                rightInset = rightCutout,
                bottomInset = bottomBar,
                imeInset = 0.dp,
            ) {
                LineDetailContentView(
                    lineId = "28",
                    state = state,
                    onBack = {},
                    onSelectDirection = {},
                    onToggleStar = {},
                    onOpenStop = { _, _, _ -> },
                )
            }
        }

        val listBounds = compose.onNode(hasVerticalScroll).getBoundsInRoot()
        assertEquals(
            "El itinerario debe llegar edge-to-edge al borde inferior sin navigationBarsPadding",
            viewportHeight.value,
            listBounds.bottom.value,
            1f,
        )
        assertEquals(
            "El inset izquierdo del shell no debe duplicarse en el detalle de linea",
            leftCutout.value,
            listBounds.left.value,
            1f,
        )
        assertEquals(
            "El inset derecho del shell no debe duplicarse en el detalle de linea",
            (viewportWidth - rightCutout).value,
            listBounds.right.value,
            1f,
        )

        compose.onNode(hasVerticalScroll).performScrollToIndex(stops.lastIndex)
        compose.waitForIdle()

        val lastStop = compose.onNodeWithText("Parada Itinerario 18").getBoundsInRoot()
        val expectedBottom = viewportHeight - bottomBar - DesignTokens.spacingXl
        assertTrue(
            "La ultima parada del itinerario debe quedar por encima de bottomBar + spacingXl (${lastStop.bottom} <= $expectedBottom)",
            lastStop.bottom <= expectedBottom + 1.dp,
        )

        val bottomBarTop = viewportHeight - bottomBar

        state = LineDetailUiState(catalogReady = false)
        compose.waitForIdle()
        val catalogErr = compose.onNodeWithText(context.getString(R.string.catalog_error_body)).getBoundsInRoot()
        assertTrue("El error de catalogo en detalle de linea debe despejar bottomBar", catalogErr.bottom <= bottomBarTop)

        state = LineDetailUiState(catalogReady = true, line = null)
        compose.waitForIdle()
        val notFound = compose.onNodeWithText(context.getString(R.string.line_not_found_body)).getBoundsInRoot()
        assertTrue("El estado linea no encontrada debe despejar bottomBar", notFound.bottom <= bottomBarTop)

        state = LineDetailUiState(catalogReady = true, line = line, itineraries = emptyList())
        compose.waitForIdle()
        val noItineraries = compose.onNodeWithText(context.getString(R.string.line_no_itineraries_body)).getBoundsInRoot()
        assertTrue("El estado sin itinerarios debe despejar bottomBar", noItineraries.bottom <= bottomBarTop)
    }

    @Test
    fun `Paradas Cercanas con ubicacion despeja dock y conserva scroll edge-to-edge`() {
        val viewportHeight = 800.dp
        val bottomBar = 48.dp
        val dockTotal = DesignTokens.bottomDockClearance + bottomBar
        val rows = (1..12).map { idx ->
            StopRow("nb$idx", "Cercana $idx", listOf("5"), meters = idx * 80L, walkMinutes = idx, starred = false)
        }

        compose.setContent {
            InsetViewport(
                height = viewportHeight,
                bottomInset = bottomBar,
                imeInset = 0.dp,
            ) {
                StopsContentView(
                    state = StopsUiState(
                        catalogReady = true,
                        tab = StopsTab.NEARBY,
                        location = LocationState.Located(43.32, -1.98),
                        rows = rows,
                        coordinatesAttribution = "OpenStreetMap",
                    ),
                    onQueryChange = {},
                    onTabChange = {},
                    onRefreshLocation = {},
                    onOpenStop = { _, _, _ -> },
                    onToggleStar = {},
                    onAskLocation = {},
                    onRetryLocation = {},
                )
            }
        }

        val listBounds = compose.onNode(hasVerticalScroll).getBoundsInRoot()
        assertEquals(
            "La lista de Cercanas debe mantener viewport edge-to-edge",
            viewportHeight.value,
            listBounds.bottom.value,
            1f,
        )

        // Índice 0 = SectionLabel, 1..12 = rows, 13 = NearbyFootnote
        compose.onNode(hasVerticalScroll).performScrollToIndex(rows.size + 1)
        compose.waitForIdle()

        val footnote = compose.onNodeWithText(
            context.getString(R.string.osm_attribution, "OpenStreetMap"),
        ).getBoundsInRoot()
        assertTrue(
            "El pie de atribucion en Cercanas debe despejar el dock (${footnote.bottom} <= ${viewportHeight - dockTotal - DesignTokens.spacingLg})",
            footnote.bottom <= viewportHeight - dockTotal - DesignTokens.spacingLg + 1.dp,
        )
    }
}
