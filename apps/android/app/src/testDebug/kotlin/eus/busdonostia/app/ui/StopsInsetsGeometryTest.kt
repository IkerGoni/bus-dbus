package eus.busdonostia.app.ui

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.test.core.app.ApplicationProvider
import eus.busdonostia.app.R
import eus.busdonostia.app.ui.components.LocalReducedMotion
import eus.busdonostia.app.ui.stops.LocationState
import eus.busdonostia.app.ui.stops.StopRow
import eus.busdonostia.app.ui.stops.StopsContentView
import eus.busdonostia.app.ui.stops.StopsTab
import eus.busdonostia.app.ui.stops.StopsUiState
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
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w480dp-h800dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class StopsInsetsGeometryTest {
    @get:Rule val compose = createComposeRule()

    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private val verticalScroll = SemanticsMatcher("vertical scroll") {
        SemanticsProperties.VerticalScrollAxisRange in it.config
    }
    private val lines = listOf("5", "8", "9", "13", "21", "25", "26", "28", "B4")
    private val rows = listOf("Centro", "Aiete").mapIndexed { index, suffix ->
        StopRow(
            stopId = "internal-$index",
            name = "Avenida de la Libertad hacia $suffix",
            lineIds = lines,
            meters = 140,
            walkMinutes = 2,
            mainDestination = "Hospital Universitario Donostia por $suffix",
            starred = false,
        )
    }

    @Composable
    private fun Viewport(
        ime: Dp,
        height: Dp = 800.dp,
        fontScale: Float = 1f,
        left: Dp = 0.dp,
        right: Dp = 0.dp,
        content: @Composable () -> Unit,
    ) {
        BusDonostiaTheme {
            CompositionLocalProvider(
                LocalReducedMotion provides true,
                LocalDensity provides Density(1f, fontScale),
            ) {
                Box(Modifier.size(360.dp, height)) {
                    RootInsetsHost(
                        routeShowsDock = true,
                        topChrome = WindowInsets(top = 24.dp),
                        horizontalChrome = WindowInsets(left = left, right = right),
                        bottomChrome = WindowInsets(bottom = 48.dp),
                        imeInsets = WindowInsets(bottom = ime),
                        dock = { measured ->
                            Box(Modifier.fillMaxWidth().height(DesignTokens.bottomDockClearance))
                            measured(DesignTokens.bottomDockClearance)
                        },
                        content = content,
                    )
                }
            }
        }
    }

    @Composable
    private fun Content(
        state: StopsUiState,
        query: (String) -> Unit = {},
        open: (String, String?, String?) -> Unit = { _, _, _ -> },
        star: (StopRow) -> Unit = {},
        tab: (StopsTab) -> Unit = {},
    ) {
        StopsContentView(state, query, tab, {}, open, star, {}, {})
    }

    private fun card(row: StopRow) = hasClickAction() and (hasText(row.name) or hasAnyDescendant(hasText(row.name)))
    private fun inCard(row: StopRow, matcher: SemanticsMatcher) = matcher and hasAnyAncestor(card(row))

    private fun layout(row: StopRow, text: String): TextLayoutResult {
        val results = mutableListOf<TextLayoutResult>()
        compose.onNode(inCard(row, hasText(text)), useUnmergedTree = true)
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(results) }
        return results.single().also {
            assertFalse("Texto sin recorte vertical: $text", it.didOverflowHeight)
            // SoftWrap=false badges may retain a wider paragraph than their measured Text.
            // Check actual glyph boxes, not that paragraph's unused trailing width.
            for (index in text.indices) {
                val glyph = it.getBoundingBox(index)
                assertTrue("Glifo dentro del ancho medido: $text", glyph.left >= -0.5f && glyph.right <= it.size.width + 0.5f)
                assertTrue("Glifo dentro de la altura medida: $text", glyph.top >= -0.5f && glyph.bottom <= it.size.height + 0.5f)
            }
            assertEquals(text.length, it.getLineEnd(it.lineCount - 1, visibleEnd = true))
            for (line in 0 until it.lineCount) assertFalse(it.isLineEllipsized(line))
        }
    }

    /** Scrolls a rendered descendant, including the end of a card taller than the viewport. */
    private fun reveal(row: StopRow, matcher: SemanticsMatcher, lastLine: TextLayoutResult? = null): DpRect {
        compose.onNode(verticalScroll).performScrollToNode(card(row))
        val node = compose.onNode(inCard(row, matcher), useUnmergedTree = true)
        val bounds = node.getUnclippedBoundsInRoot()
        val targetTop = bounds.top.value + (lastLine?.let { it.getLineTop(it.lineCount - 1) } ?: 0f)
        val viewport = compose.onNode(verticalScroll).getBoundsInRoot()
        compose.onNode(verticalScroll).performSemanticsAction(SemanticsActions.ScrollBy) {
            it(0f, targetTop - viewport.top.value - 4f)
        }
        compose.waitForIdle()
        val actual = node.getUnclippedBoundsInRoot()
        val owner = compose.onNode(card(row)).getUnclippedBoundsInRoot()
        assertTrue("Elemento dentro del ancho de su tarjeta", actual.left >= owner.left && actual.right <= owner.right)
        assertTrue("Elemento dentro de la altura de su tarjeta", actual.top >= owner.top && actual.bottom <= owner.bottom)
        val visible = node.getBoundsInRoot()
        if (lastLine == null) {
            assertEquals("No se acepta una fila parcialmente invisible", actual.height.value, visible.height.value, 0.5f)
            assertTrue(visible.top >= viewport.top && visible.bottom <= viewport.bottom)
        } else {
            val suffixTop = actual.top.value + lastLine.getLineTop(lastLine.lineCount - 1)
            val suffixBottom = actual.top.value + lastLine.getLineBottom(lastLine.lineCount - 1)
            assertTrue("Sufijo diferenciador renderizado en la franja segura", suffixTop >= viewport.top.value && suffixBottom <= viewport.bottom.value)
        }
        return actual
    }

    @Test
    fun `100 dp con IME y fuente ampliada permite distinguir nombres destinos y nueve badges por tarjeta`() {
        compose.setContent {
            Viewport(ime = 676.dp, fontScale = 1.5f) {
                Content(StopsUiState(catalogReady = true, query = "Libertad", rows = rows))
            }
        }
        val viewport = compose.onNode(verticalScroll).getBoundsInRoot()
        assertEquals(24f, viewport.top.value, 0.5f)
        assertEquals(124f, viewport.bottom.value, 0.5f)
        rows.forEach { row ->
            compose.onNode(verticalScroll).performScrollToNode(card(row))
            val nameLayout = layout(row, row.name)
            assertTrue("Nombre largo envuelve", nameLayout.lineCount > 1)
            reveal(row, hasText(row.name), nameLayout)
            val destination = checkNotNull(row.mainDestination)
            val destinationLayout = layout(row, destination)
            assertTrue("Destino largo envuelve", destinationLayout.lineCount > 1)
            reveal(row, hasText(destination), destinationLayout)
            lines.forEachIndexed { index, line ->
                val badge = hasContentDescription(context.getString(R.string.a11y_line, line))
                val bounds = reveal(row, badge)
                layout(row, line)
                assertEquals(DesignTokens.lineBadgeSize.value * 1.5f, bounds.height.value, 0.5f)
                if (index == lines.lastIndex) {
                    // Compare positions in card coordinates: scrolling must not disguise horizontal overflow.
                    val b4 = compose.onNode(inCard(row, badge), true).getUnclippedBoundsInRoot()
                    val first = compose.onNode(inCard(row, hasContentDescription(context.getString(R.string.a11y_line, lines.first()))), true)
                        .getUnclippedBoundsInRoot()
                    assertTrue("B4 envuelve a otra fila dentro de esta tarjeta", b4.top > first.top)
                }
            }
            val distance = context.getString(R.string.stops_distance_walk, context.getString(R.string.distance_m, 140), 2)
            reveal(row, hasText(distance))
            layout(row, distance)
            fun bounds(text: String) = compose.onNode(inCard(row, hasText(text)), true).getUnclippedBoundsInRoot()
            assertTrue("Nombre y destino no se solapan", bounds(row.name).bottom <= bounds(destination).top)
            assertTrue("Destino y badges no se solapan", bounds(destination).bottom <= bounds(lines.first()).top)
            assertTrue("Distancia debajo de los badges, sin taparlos", bounds("B4").bottom <= bounds(distance).top)
        }
    }

    @Test
    fun `ultimo resultado despeja IME una vez y recupera viewport amplio y dock al cerrarlo`() {
        var ime by mutableStateOf(280.dp)
        val many = (1..12).map { rows.first().copy(stopId = "s$it", name = "Parada $it") }
        val last = many.last()
        compose.setContent {
            Viewport(ime) { Content(StopsUiState(catalogReady = true, query = "Parada", rows = many)) }
        }
        reveal(last, SemanticsMatcher.keyIsDefined(SemanticsProperties.ToggleableState))
        compose.onNode(verticalScroll).performScrollToIndex(15)
        compose.waitForIdle()
        assertEquals(520f - DesignTokens.spacingLg.value - DesignTokens.spacingXxs.value, compose.onNode(card(last)).getUnclippedBoundsInRoot().bottom.value, 1f)
        ime = 0.dp
        compose.waitForIdle()
        assertEquals(800f, compose.onNode(verticalScroll).getBoundsInRoot().bottom.value, 1f)
        compose.onNode(verticalScroll).performScrollToIndex(15)
        compose.waitForIdle()
        assertEquals(800f - 48f - DesignTokens.bottomDockClearance.value - DesignTokens.spacingLg.value - DesignTokens.spacingXxs.value,
            compose.onNode(card(last)).getUnclippedBoundsInRoot().bottom.value, 1f)
        val whole = compose.onNode(card(last)).getBoundsInRoot()
        assertEquals(compose.onNode(card(last)).getUnclippedBoundsInRoot().height.value, whole.height.value, 0.5f)
    }

    @Test
    fun `buscador conserva foco consulta y callbacks con IME abierto y lista desplazada`() {
        var query by mutableStateOf("Libertad")
        var ime by mutableStateOf(676.dp)
        var opened: String? = null
        var starred: String? = null
        compose.setContent {
            Viewport(ime) {
                Content(StopsUiState(catalogReady = true, query = query, rows = rows),
                    query = { query = it }, open = { id, _, _ -> opened = id }, star = { starred = it.stopId })
            }
        }
        compose.onNode(verticalScroll).performScrollToNode(hasSetTextAction())
        compose.onNode(hasSetTextAction()).performClick().performTextReplacement("Avenida")
        compose.onNode(hasSetTextAction()).assertIsFocused()
        reveal(rows.last(), SemanticsMatcher.keyIsDefined(SemanticsProperties.ToggleableState))
        val star = compose.onNode(inCard(rows.last(), SemanticsMatcher.keyIsDefined(SemanticsProperties.ToggleableState)), true)
        assertTrue("Estrella conserva objetivo táctil", star.getUnclippedBoundsInRoot().height >= DesignTokens.touchTargetMin)
        star.performTouchInput { click(center) }
        assertEquals(rows.last().stopId, starred)
        assertEquals(null, opened)
        reveal(rows.last(), hasText("B4"))
        compose.onNode(inCard(rows.last(), hasText("B4")), true).performTouchInput { click(center) }
        assertEquals(rows.last().stopId, opened)
        compose.onNode(verticalScroll).performScrollToNode(hasSetTextAction())
        compose.onNode(hasSetTextAction()).assertIsFocused()
        assertEquals("Avenida", query)
        ime = 0.dp
        compose.waitForIdle()
        compose.onNode(hasSetTextAction()).assertIsFocused()
        assertEquals(800f, compose.onNode(verticalScroll).getBoundsInRoot().bottom.value, 0.5f)
    }

    @Test
    fun `resultados a vacio conserva foco y permite alcanzar el mensaje con IME abierto`() {
        var populated by mutableStateOf(true)
        compose.setContent {
            Viewport(676.dp) {
                Content(StopsUiState(catalogReady = true, query = "Libertad", rows = if (populated) rows else emptyList()))
            }
        }
        compose.onNode(verticalScroll).performScrollToNode(hasSetTextAction())
        compose.onNode(hasSetTextAction()).performClick().assertIsFocused()
        populated = false
        compose.waitForIdle()
        compose.onNode(hasSetTextAction()).assertIsFocused()
        val body = context.getString(R.string.stops_no_results_body)
        compose.onNode(verticalScroll).performScrollToNode(hasText(body))
        compose.onNodeWithText(body).assertExists()
        assertEquals(124f, compose.onNode(verticalScroll).getBoundsInRoot().bottom.value, 0.5f)
    }

    @Test
    fun `gesto vertical desplaza resultados en la franja de 100 dp en ambos sentidos`() {
        compose.setContent {
            Viewport(676.dp) {
                Content(StopsUiState(catalogReady = true, query = "Libertad", rows = rows))
            }
        }
        compose.onNode(verticalScroll).performScrollToNode(card(rows.first()))
        fun scrollPosition() = compose.onNode(verticalScroll).fetchSemanticsNode()
            .config[SemanticsProperties.VerticalScrollAxisRange].value()
        val before = scrollPosition()
        compose.onNode(verticalScroll).performTouchInput { swipeUp() }
        val afterUp = scrollPosition()
        assertTrue("El gesto llega a los resultados inferiores", afterUp > before)
        compose.onNode(verticalScroll).performTouchInput { swipeDown() }
        assertTrue("El gesto permite volver a los resultados anteriores", scrollPosition() < afterUp)
    }

    @Test
    fun `tabs sin consulta y cutout horizontal mantienen resultados y acciones alcanzables`() {
        var tab by mutableStateOf(StopsTab.FAVORITES)
        compose.setContent {
            Viewport(0.dp, height = 480.dp, left = 12.dp, right = 20.dp) {
                Content(StopsUiState(catalogReady = true, tab = tab, location = LocationState.Located(43.32, -1.98), rows = rows), tab = { tab = it })
            }
        }
        compose.onNodeWithText(context.getString(R.string.stops_tab_recents)).performClick()
        assertEquals(StopsTab.RECENTS, tab)
        compose.onNode(verticalScroll).performScrollToNode(card(rows.last()))
        reveal(rows.last(), hasText("B4"))
        val card = compose.onNode(card(rows.last())).getUnclippedBoundsInRoot()
        assertEquals(12f + DesignTokens.spacingLg.value, card.left.value, 0.5f)
        assertEquals(360f - 20f - DesignTokens.spacingLg.value, card.right.value, 0.5f)
    }
}
