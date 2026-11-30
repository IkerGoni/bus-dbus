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
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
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

    private fun assertNodeWithinSafeBandUnclipped(
        matcher: SemanticsMatcher,
        label: String,
        safeTop: Dp,
        safeBottom: Dp,
    ) {
        val density = Density(1f)
        compose.onNode(hasVerticalScroll).performScrollToNode(matcher)
        compose.waitForIdle()
        val node = compose.onNode(matcher)
        val bounds = node.getBoundsInRoot()
        val measuredHeight = with(density) { node.fetchSemanticsNode().size.height.toDp() }
        assertTrue(
            "'$label' debe quedar por debajo del inset superior seguro (${bounds.top} >= $safeTop)",
            bounds.top >= safeTop - 0.5.dp,
        )
        assertTrue(
            "'$label' debe quedar integro por encima del limite inferior seguro (${bounds.bottom} <= $safeBottom)",
            bounds.bottom <= safeBottom + 0.5.dp,
        )
        assertEquals(
            "'$label' no debe sufrir recorte en getBoundsInRoot()",
            measuredHeight.value,
            bounds.height.value,
            0.5f,
        )
    }

    @Test
    fun `Inicio vacio mantiene CTAs sobre dock y sobre IME incluso con consulta vacia`() {
        val viewportHeight = 800.dp
        val topInset = 24.dp
        val bottomBar = 48.dp
        val dockTotal = DesignTokens.bottomDockClearance + bottomBar
        var imeHeight by mutableStateOf(0.dp)

        compose.setContent {
            InsetViewport(
                height = viewportHeight,
                topInset = topInset,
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
        val listClosed = compose.onNode(hasVerticalScroll).getBoundsInRoot()
        assertEquals("El scroll de Inicio debe respetar topSafeInset", topInset.value, listClosed.top.value, 1f)
        assertEquals("Con teclado cerrado Inicio debe ser edge-to-edge hasta el borde inferior", viewportHeight.value, listClosed.bottom.value, 1f)

        val linesClosed = compose.onNode(hasClickAction() and hasText(linesLabel)).getBoundsInRoot()
        assertTrue(
            "Con teclado cerrado el segundo CTA debe quedar sobre el dock (${linesClosed.bottom} <= ${viewportHeight - dockTotal})",
            linesClosed.bottom <= viewportHeight - dockTotal,
        )

        imeHeight = 280.dp
        compose.waitForIdle()

        compose.onNodeWithTag("test-dock").assertDoesNotExist()
        val nearbyOpen = compose.onNode(hasClickAction() and hasText(nearbyLabel)).getBoundsInRoot()
        val linesOpen = compose.onNode(hasClickAction() and hasText(linesLabel)).getBoundsInRoot()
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
    fun `Inicio en franja segura de 100 dp sobre IME mantiene CTAs y filas integros, foco estable y safe top`() {
        val topInset = 24.dp
        val imeHeight = 260.dp
        val viewportHeight = 384.dp // 384 - 260 - 24 = 100 dp exactos de franja segura
        val imeTop = viewportHeight - imeHeight
        val stops = (1..8).map { idx ->
            CatalogStop(
                cod = "cs$idx",
                desc = "Parada Franja $idx",
                lines = listOf("28"),
                destinations = listOf("Centro"),
            )
        }
        var currentIme by mutableStateOf(0.dp)
        var state by mutableStateOf(HomeUiState(catalogReady = true, alertsLoaded = true, query = ""))

        compose.setContent {
            InsetViewport(
                height = viewportHeight,
                topInset = topInset,
                bottomInset = 48.dp,
                imeInset = currentIme,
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

        // 1. Enfocar buscador con IME cerrado y abrir IME dinamicamente
        val searchMatcher = hasSetTextAction()
        compose.onNode(searchMatcher).performClick()
        compose.onNode(searchMatcher).assertIsFocused()

        currentIme = imeHeight
        compose.waitForIdle()
        compose.onNode(searchMatcher).assertIsFocused()

        val listBounds = compose.onNode(hasVerticalScroll).getBoundsInRoot()
        assertEquals("La franja segura debe empezar exactamente en topSafeInset", topInset.value, listBounds.top.value, 0.5f)
        assertEquals("La franja segura con IME debe terminar exactamente en imeTop", imeTop.value, listBounds.bottom.value, 0.5f)

        // 2. Ambos CTAs de Inicio vacio alcanzables e integros dentro de [topInset, imeTop]
        val nearbyLabel = context.getString(R.string.home_cta_nearby)
        val linesLabel = context.getString(R.string.home_cta_lines)
        assertNodeWithinSafeBandUnclipped(hasClickAction() and hasText(nearbyLabel), nearbyLabel, topInset, imeTop)
        assertNodeWithinSafeBandUnclipped(hasClickAction() and hasText(linesLabel), linesLabel, topInset, imeTop)

        // 3. Volver al buscador: nunca debajo de topSafeInset y sigue enfocado
        assertNodeWithinSafeBandUnclipped(searchMatcher, "SearchPill Inicio", topInset, imeTop)
        compose.onNode(searchMatcher).assertIsFocused()

        // 4. Transiciones vacio -> lista de resultados -> busqueda vacia -> vacio conservando foco real
        state = HomeUiState(catalogReady = true, alertsLoaded = true, query = "Parada", stopResults = stops)
        compose.waitForIdle()
        compose.onNode(searchMatcher).assertIsFocused()

        assertNodeWithinSafeBandUnclipped(hasText("Parada Franja 1"), "Parada Franja 1", topInset, imeTop)
        assertNodeWithinSafeBandUnclipped(hasText("Parada Franja 8"), "Parada Franja 8", topInset, imeTop)

        compose.onNode(hasVerticalScroll).performScrollToIndex(1)
        compose.waitForIdle()
        compose.onNode(searchMatcher).assertIsFocused()
        val searchAfterResults = compose.onNode(searchMatcher).getBoundsInRoot()
        assertTrue("El buscador nunca debe quedar bajo topSafeInset", searchAfterResults.top >= topInset - 0.5.dp)

        state = HomeUiState(catalogReady = true, alertsLoaded = true, query = "sin-match")
        compose.waitForIdle()
        compose.onNode(searchMatcher).assertIsFocused()

        state = HomeUiState(catalogReady = true, alertsLoaded = true, query = "")
        compose.waitForIdle()
        compose.onNode(searchMatcher).assertIsFocused()

        // 5. Cerrar IME dinamicamente: mantiene foco y recupera scroll edge-to-edge
        currentIme = 0.dp
        compose.waitForIdle()
        compose.onNode(searchMatcher).assertIsFocused()
        assertEquals(
            "Al cerrar el IME el LazyColumn debe recuperar el borde inferior edge-to-edge",
            viewportHeight.value,
            compose.onNode(hasVerticalScroll).getBoundsInRoot().bottom.value,
            0.5f,
        )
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
    fun `Inicio resultados de busqueda despeja IME sin duplicar dock y conserva edge-to-edge sin IME`() {
        val viewportHeight = 800.dp
        val topInset = 24.dp
        var imeHeight by mutableStateOf(280.dp)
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
                topInset = topInset,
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

        val imeTop = viewportHeight - imeHeight
        assertNodeWithinSafeBandUnclipped(hasText("Parada Busqueda 14"), "Parada Busqueda 14", topInset, imeTop)
        val lastItem = compose.onNodeWithText("Parada Busqueda 14").getBoundsInRoot()
        val expectedBottom = imeTop - DesignTokens.spacingLg
        assertEquals(
            "El ultimo resultado debe quedar sobre IME + spacingLg sin sumar dock",
            expectedBottom.value,
            lastItem.bottom.value,
            2f,
        )

        imeHeight = 0.dp
        compose.waitForIdle()
        assertEquals(
            "Sin IME el LazyColumn de resultados debe ser edge-to-edge",
            viewportHeight.value,
            compose.onNode(hasVerticalScroll).getBoundsInRoot().bottom.value,
            1f,
        )
    }

    @Test
    fun `Inicio con favoritas y consulta vacia despeja IME y mantiene edge-to-edge sin IME`() {
        val viewportHeight = 800.dp
        val topInset = 24.dp
        var imeHeight by mutableStateOf(280.dp)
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
                topInset = topInset,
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

        val imeTop = viewportHeight - imeHeight
        assertNodeWithinSafeBandUnclipped(hasText("Favorita Inicio 10"), "Favorita Inicio 10", topInset, imeTop)

        imeHeight = 0.dp
        compose.waitForIdle()
        assertEquals(
            "Sin IME la lista de favoritas en Inicio debe ser edge-to-edge",
            viewportHeight.value,
            compose.onNode(hasVerticalScroll).getBoundsInRoot().bottom.value,
            1f,
        )
    }

    @Test
    fun `Inicio error de catalogo y busqueda vacia despejan dock e IME`() {
        val viewportHeight = 800.dp
        val topInset = 24.dp
        val imeHeight = 280.dp
        val imeTop = viewportHeight - imeHeight
        var state by mutableStateOf(HomeUiState(catalogReady = false))

        compose.setContent {
            InsetViewport(
                height = viewportHeight,
                topInset = topInset,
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
        assertTrue("El error de catalogo en Inicio debe quedar en [topInset, imeTop]", errorBody.top >= topInset && errorBody.bottom <= imeTop)

        state = HomeUiState(catalogReady = true, alertsLoaded = true, query = "inexistente")
        compose.waitForIdle()

        val emptySearchBody = compose.onNodeWithText(context.getString(R.string.home_search_empty_body)).getBoundsInRoot()
        assertTrue("La busqueda vacia en Inicio debe quedar en [topInset, imeTop]", emptySearchBody.top >= topInset && emptySearchBody.bottom <= imeTop)
    }

    @Test
    fun `Paradas en franja de 100 dp sobre IME mantiene foco en transiciones vacio-lista y CTAs o filas integros`() {
        val topInset = 24.dp
        val imeHeight = 260.dp
        val viewportHeight = 384.dp // 100 dp exactos de franja segura [24, 124]
        val imeTop = viewportHeight - imeHeight
        val manyLines = listOf("5", "28", "13", "16", "24", "25", "27", "40", "B4")
        val rows = (1..8).map { idx ->
            StopRow(
                stopId = "st$idx",
                name = "Parada Compacta $idx",
                lineIds = manyLines,
                meters = 140L,
                walkMinutes = 2,
                mainDestination = "Hacia Ospitaleak",
                starred = false,
            )
        }
        var currentIme by mutableStateOf(0.dp)
        var state by mutableStateOf(
            StopsUiState(
                catalogReady = true,
                query = "",
                tab = StopsTab.FAVORITES,
                rows = emptyList(),
            ),
        )

        compose.setContent {
            InsetViewport(
                height = viewportHeight,
                topInset = topInset,
                bottomInset = 48.dp,
                imeInset = currentIme,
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

        val searchMatcher = hasSetTextAction()
        compose.onNode(searchMatcher).performClick()
        compose.onNode(searchMatcher).assertIsFocused()

        currentIme = imeHeight
        compose.waitForIdle()
        compose.onNode(searchMatcher).assertIsFocused()

        // CTA de favoritas vacias integro dentro de [topInset, imeTop]
        val ctaLabel = context.getString(R.string.home_cta_nearby)
        assertNodeWithinSafeBandUnclipped(hasClickAction() and hasText(ctaLabel), ctaLabel, topInset, imeTop)

        // Volver a SearchPill: safe top respetado y foco mantenido
        assertNodeWithinSafeBandUnclipped(searchMatcher, "SearchPill Paradas", topInset, imeTop)
        compose.onNode(searchMatcher).assertIsFocused()

        // Transicion vacio -> resultados de busqueda realistas (destino, distancia, multiples lineas) manteniendo foco
        state = StopsUiState(catalogReady = true, query = "Parada", rows = rows)
        compose.waitForIdle()
        compose.onNode(searchMatcher).assertIsFocused()

        val targetCardMatcher = hasClickAction() and hasText("Parada Compacta 8")
        assertNodeWithinSafeBandUnclipped(targetCardMatcher, "StopCard Parada Compacta 8", topInset, imeTop)

        val density = Density(1f)
        val cardNode = compose.onNode(targetCardMatcher)
        val cardBounds = cardNode.getBoundsInRoot()
        assertTrue(
            "La variante compacta de StopCard debe medir < 90 dp (${cardBounds.height})",
            cardBounds.height < 90.dp,
        )

        // Comprueba que el nodo clicable contiene titulo, distancia y destino, y que badges + FavoriteStar caben integros
        val expectedDistance = context.getString(R.string.stops_distance_walk, context.getString(R.string.distance_m, 140L), 2)
        val cardTexts = cardNode.fetchSemanticsNode().config[SemanticsProperties.Text].map { it.text }
        assertTrue("El card compacto debe exponer el nombre de parada", "Parada Compacta 8" in cardTexts)
        assertTrue("El card compacto debe exponer la distancia a pie", expectedDistance in cardTexts)
        assertTrue("El card compacto debe exponer el destino principal", "Hacia Ospitaleak" in cardTexts)

        val starDesc = context.getString(R.string.a11y_favorite_stop, "Parada Compacta 8")
        val starNode = compose.onNodeWithContentDescription(starDesc)
        val starBounds = starNode.getBoundsInRoot()
        val starMeasured = with(density) { starNode.fetchSemanticsNode().size.height.toDp() }
        assertTrue("FavoriteStar debe quedar dentro de [topInset, imeTop]", starBounds.top >= topInset - 0.5.dp && starBounds.bottom <= imeTop + 0.5.dp)
        assertEquals("FavoriteStar no debe recortarse", starMeasured.value, starBounds.height.value, 0.5f)

        // Todas las LineBadge permanecen compuestas (sin truncar lineas) y la fila de badges cae integra en [topInset, imeTop]
        val firstBadge = compose.onAllNodesWithContentDescription(context.getString(R.string.a11y_line, "5"), useUnmergedTree = true)[0]
        val firstBadgeBounds = firstBadge.getBoundsInRoot()
        assertTrue(
            "Los badges del card compacto deben quedar integros en [topInset, imeTop]",
            firstBadgeBounds.top >= topInset - 0.5.dp && firstBadgeBounds.bottom <= imeTop + 0.5.dp,
        )
        assertTrue(
            "Todas las lineas (incluyendo la ultima B4) deben existir sin truncarse",
            compose.onAllNodesWithContentDescription(context.getString(R.string.a11y_line, "B4"), useUnmergedTree = true)
                .fetchSemanticsNodes().isNotEmpty(),
        )

        compose.onNode(hasVerticalScroll).performScrollToIndex(1)
        compose.waitForIdle()
        compose.onNode(searchMatcher).assertIsFocused()

        state = StopsUiState(catalogReady = true, query = "nada", rows = emptyList())
        compose.waitForIdle()
        compose.onNode(searchMatcher).assertIsFocused()

        currentIme = 0.dp
        compose.waitForIdle()
        compose.onNode(searchMatcher).assertIsFocused()
        assertEquals(viewportHeight.value, compose.onNode(hasVerticalScroll).getBoundsInRoot().bottom.value, 0.5f)
    }

    @Test
    fun `Paradas busqueda, error de catalogo y vacios despejan IME sin sumar dock`() {
        val viewportHeight = 800.dp
        val topInset = 24.dp
        val imeHeight = 280.dp
        val imeTop = viewportHeight - imeHeight
        val rows = (1..12).map { idx ->
            StopRow("st$idx", "Parada Lista $idx", listOf("5", "28"), starred = false)
        }
        var state by mutableStateOf(StopsUiState(catalogReady = true, query = "Parada", rows = rows))

        compose.setContent {
            InsetViewport(
                height = viewportHeight,
                topInset = topInset,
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

        assertNodeWithinSafeBandUnclipped(hasText("Parada Lista 12"), "Parada Lista 12", topInset, imeTop)
        val lastStop = compose.onNodeWithText("Parada Lista 12").getBoundsInRoot()
        assertTrue(
            "La ultima parada buscada debe despejar el IME (${lastStop.bottom} <= ${imeTop - DesignTokens.spacingLg})",
            lastStop.bottom <= imeTop - DesignTokens.spacingLg,
        )
        assertTrue(
            "La ultima parada buscada no debe sumar dock + IME (${lastStop.bottom} > ${imeTop - DesignTokens.bottomDockClearance})",
            lastStop.bottom > imeTop - DesignTokens.bottomDockClearance,
        )

        state = StopsUiState(catalogReady = false)
        compose.waitForIdle()
        val catalogErr = compose.onNodeWithText(context.getString(R.string.catalog_error_body)).getBoundsInRoot()
        assertTrue("El error de catalogo en Paradas debe despejar el IME", catalogErr.bottom <= imeTop)

        state = StopsUiState(catalogReady = true, query = "nada", rows = emptyList())
        compose.waitForIdle()
        val noResults = compose.onNodeWithText(context.getString(R.string.stops_no_results_body)).getBoundsInRoot()
        assertTrue("La busqueda sin resultados en Paradas debe despejar el IME", noResults.bottom <= imeTop)

        state = StopsUiState(catalogReady = true, query = "", tab = StopsTab.FAVORITES, rows = emptyList())
        compose.waitForIdle()
        val cta = compose.onNode(hasClickAction() and hasText(context.getString(R.string.home_cta_nearby))).getBoundsInRoot()
        assertTrue("El CTA de favoritas vacias en Paradas debe despejar el IME", cta.bottom <= imeTop)

        state = StopsUiState(catalogReady = true, query = "", tab = StopsTab.RECENTS, rows = emptyList())
        compose.waitForIdle()
        val recentsCta = compose.onNode(hasClickAction() and hasText(context.getString(R.string.home_cta_nearby))).getBoundsInRoot()
        assertTrue("El CTA de recientes vacias en Paradas debe despejar el IME", recentsCta.bottom <= imeTop)
    }

    @Test
    fun `Lineas en franja de 100 dp sobre IME mantiene foco en transiciones vacio-lista y filas o CTA integros`() {
        val topInset = 24.dp
        val imeHeight = 260.dp
        val viewportHeight = 384.dp // 100 dp exactos de franja segura [24, 124]
        val imeTop = viewportHeight - imeHeight
        val lines = (1..10).map { idx ->
            LineRow(lineId = "$idx", destinations = listOf("Destino Compacto $idx"), night = false, starred = false)
        }
        var currentIme by mutableStateOf(0.dp)
        var state by mutableStateOf(
            LinesUiState(
                catalogReady = true,
                query = "",
                filter = LinesFilter.FAVORITES,
                rows = emptyList(),
            ),
        )

        compose.setContent {
            InsetViewport(
                height = viewportHeight,
                topInset = topInset,
                bottomInset = 48.dp,
                imeInset = currentIme,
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

        val searchMatcher = hasSetTextAction()
        compose.onNode(searchMatcher).performClick()
        compose.onNode(searchMatcher).assertIsFocused()

        currentIme = imeHeight
        compose.waitForIdle()
        compose.onNode(searchMatcher).assertIsFocused()

        val showAllLabel = context.getString(R.string.lines_show_all)
        assertNodeWithinSafeBandUnclipped(hasClickAction() and hasText(showAllLabel), showAllLabel, topInset, imeTop)

        assertNodeWithinSafeBandUnclipped(searchMatcher, "SearchPill Lineas", topInset, imeTop)
        compose.onNode(searchMatcher).assertIsFocused()

        state = LinesUiState(catalogReady = true, query = "Destino", filter = LinesFilter.ALL, total = lines.size, rows = lines)
        compose.waitForIdle()
        compose.onNode(searchMatcher).assertIsFocused()

        assertNodeWithinSafeBandUnclipped(hasText("Destino Compacto 10"), "Destino Compacto 10", topInset, imeTop)

        compose.onNode(hasVerticalScroll).performScrollToIndex(1)
        compose.waitForIdle()
        compose.onNode(searchMatcher).assertIsFocused()
        assertTrue(
            "El buscador de Lineas no debe quedar bajo topSafeInset",
            compose.onNode(searchMatcher).getBoundsInRoot().top >= topInset - 0.5.dp,
        )

        // Con IME aun abierto, volver de lista poblada a vacio conservando foco y estado vacio en [topInset, imeTop]
        state = LinesUiState(catalogReady = true, query = "inexistente", filter = LinesFilter.ALL, rows = emptyList())
        compose.waitForIdle()
        compose.onNode(searchMatcher).assertIsFocused()
        assertNodeWithinSafeBandUnclipped(
            hasText(context.getString(R.string.lines_no_results_body)),
            "Estado vacio Lineas",
            topInset,
            imeTop,
        )
        compose.onNode(hasVerticalScroll).performScrollToIndex(1)
        compose.waitForIdle()
        compose.onNode(searchMatcher).assertIsFocused()

        currentIme = 0.dp
        compose.waitForIdle()
        compose.onNode(searchMatcher).assertIsFocused()
        assertEquals(viewportHeight.value, compose.onNode(hasVerticalScroll).getBoundsInRoot().bottom.value, 0.5f)
    }

    @Test
    fun `Lineas despeja IME sin doble padding en lista, error de catalogo y vacios`() {
        val viewportHeight = 800.dp
        val topInset = 24.dp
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
                topInset = topInset,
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

        assertNodeWithinSafeBandUnclipped(hasText("Destino Linea 14"), "Destino Linea 14", topInset, imeTop)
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
        val favCta = compose.onNode(hasClickAction() and hasText(context.getString(R.string.lines_show_all))).getBoundsInRoot()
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
        val topInset = 24.dp
        val bottomBar = 48.dp
        val dockTotal = DesignTokens.bottomDockClearance + bottomBar
        val rows = (1..12).map { idx ->
            StopRow("nb$idx", "Cercana $idx", listOf("5"), meters = idx * 80L, walkMinutes = idx, starred = false)
        }

        compose.setContent {
            InsetViewport(
                height = viewportHeight,
                topInset = topInset,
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
            "La lista de Cercanas debe empezar en topSafeInset",
            topInset.value,
            listBounds.top.value,
            1f,
        )
        assertEquals(
            "La lista de Cercanas debe mantener viewport edge-to-edge",
            viewportHeight.value,
            listBounds.bottom.value,
            1f,
        )

        val attribution = context.getString(R.string.osm_attribution, "OpenStreetMap")
        // Cabecera, buscador, pestañas y sección preceden a las filas. Lleva el pie al final del scroll.
        val footnoteIndex = 4 + rows.size
        compose.onNode(hasVerticalScroll).performScrollToIndex(footnoteIndex)
        compose.waitForIdle()

        val footnote = compose.onNodeWithText(attribution).getBoundsInRoot()
        assertTrue(
            "El pie de atribucion en Cercanas debe despejar el dock (${footnote.bottom} <= ${viewportHeight - dockTotal - DesignTokens.spacingLg})",
            footnote.bottom <= viewportHeight - dockTotal - DesignTokens.spacingLg + 1.dp,
        )
    }
}
