package eus.busdonostia.app.ui.lines

import android.content.Context
import android.content.res.Configuration
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import eus.busdonostia.app.R
import eus.busdonostia.app.TestData
import eus.busdonostia.app.domain.CatalogIndex
import eus.busdonostia.app.ui.components.LocalReducedMotion
import eus.busdonostia.app.ui.components.SEGMENTED_LEADING_ICON_TAG_PREFIX
import eus.busdonostia.app.ui.theme.BusDonostiaTheme
import eus.busdonostia.app.ui.theme.DesignTokens
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.Locale

/** P1-6 · Lista y detalle de línea montados con estado fijo del catálogo real. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h1600dp-mdpi")
class LinesScreenUiTest {
    @get:Rule
    val compose = createComposeRule()

    private val catalog = TestData.catalog
    private val index = CatalogIndex(catalog)
    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private val publicCodes = catalog.lines.map { it.cod }.toSet()

    private fun setLines(state: LinesUiState, onFilter: (LinesFilter) -> Unit = {}) {
        compose.setContent {
            BusDonostiaTheme {
                CompositionLocalProvider(LocalReducedMotion provides true) {
                    Box(Modifier.width(360.dp)) {
                        LinesContentView(state, onQueryChange = {}, onFilterChange = onFilter, onOpenLine = {}, onToggleStar = {})
                    }
                }
            }
        }
    }

    private fun setDetail(state: LineDetailUiState, onSelect: (Int) -> Unit = {}) {
        compose.setContent {
            BusDonostiaTheme {
                CompositionLocalProvider(LocalReducedMotion provides true) {
                    LineDetailContentView(
                        lineId = state.line?.cod.orEmpty(),
                        state = state,
                        onBack = {},
                        onSelectDirection = onSelect,
                        onToggleStar = {},
                        onOpenStop = { _, _, _ -> },
                    )
                }
            }
        }
    }

    /** Ids internos de línea que no son a la vez código público (`22` de la 23, `1` de la 5…). */
    private fun assertNoInternalLineIds() {
        catalog.lines.map { it.id }.filterNot { it in publicCodes }.forEach {
            compose.onNodeWithText(it).assertDoesNotExist()
        }
    }

    private fun fontWeightOf(text: String): FontWeight? {
        val node = compose.onNodeWithText(text, useUnmergedTree = true).fetchSemanticsNode()
        val results = mutableListOf<TextLayoutResult>()
        node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(results)
        return results.single().layoutInput.style.fontWeight
    }

    @Test
    fun listaSinSubtituloConSegmentedAnchoCompletoYTarjetaSoloConNombre() {
        var chosen: LinesFilter? = null
        setLines(LinesUiState(catalogReady = true, rows = lineRows(catalog, "", LinesFilter.ALL, emptySet()))) { chosen = it }

        compose.onNodeWithText(context.resources.getQuantityString(R.plurals.lines_count, 39, 39)).assertDoesNotExist()
        compose.onNodeWithTag(LINES_FILTER_TAG).assertWidthIsEqualTo(360.dp - DesignTokens.spacingLg * 2)

        // Icono siempre a la izquierda y sin ★ duplicada en el texto.
        compose.onNodeWithText("★", substring = true).assertDoesNotExist()
        compose.onNodeWithTag("${SEGMENTED_LEADING_ICON_TAG_PREFIX}0", useUnmergedTree = true).assertDoesNotExist()
        for ((i, label) in listOf(1 to R.string.lines_filter_favorites, 2 to R.string.lines_filter_night)) {
            val icon = compose.onNodeWithTag("$SEGMENTED_LEADING_ICON_TAG_PREFIX$i", useUnmergedTree = true).getBoundsInRoot()
            val text = compose.onNodeWithText(context.getString(label), useUnmergedTree = true).getBoundsInRoot()
            assertTrue("icono $i a la izquierda de su texto", icon.right <= text.left)
        }

        // Tarjeta: badge + nombre de la línea; sin el resto de destinos.
        compose.onNodeWithText("Benta Berri").assertIsDisplayed()
        compose.onNodeWithText(" · ", substring = true).assertDoesNotExist()
        compose.onNodeWithText("Express Unibertsitatea - Zuatzu").assertDoesNotExist()
        assertNoInternalLineIds()

        compose.onNodeWithText(context.getString(R.string.lines_filter_night)).performClick()
        assertEquals(LinesFilter.NIGHT, chosen)
    }

    @Test
    fun detalleDeLa23CabeceraSelectorYTimeline() {
        val state = lineDetailState(index, "23", 0, emptySet())
        var selected: Int? = null
        setDetail(state) { selected = it }
        val res = context.resources

        // Cabecera `[23] Errondo-Puio ☆`: sin «Línea 23» y con un solo badge.
        compose.onNodeWithText("Errondo-Puio").assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.line_title, "23")).assertDoesNotExist()
        compose.onAllNodesWithContentDescription(context.getString(R.string.a11y_line, "23")).assertCountEquals(1)
        compose.onNodeWithContentDescription(context.getString(R.string.a11y_favorite_line, "23")).assertExists()

        // Selector: `Origen → Destino · N paradas`, con ⇄ y ▾.
        compose.onNodeWithText(res.getQuantityString(R.plurals.lines_itinerary_route, 9, "San Bartolome 3", "Errondo-Puio", 9))
            .assertIsDisplayed()
        compose.onNodeWithTag(LINE_ITINERARY_SELECTOR_TAG).assertHasClickAction()
        compose.onNodeWithContentDescription(context.getString(R.string.lines_itinerary_choose), useUnmergedTree = true).assertExists()
        compose.onNodeWithTag(LINE_ITINERARY_REVERSE_TAG).performClick()
        assertEquals(1, selected)

        // Timeline: sin números de orden; origen y destino en negrita.
        compose.onNodeWithText("01").assertDoesNotExist()
        compose.onNodeWithText("1").assertDoesNotExist()
        assertEquals(FontWeight.Bold, fontWeightOf("San Bartolome 3"))
        assertEquals(FontWeight.Bold, fontWeightOf("Borroto 20"))
        assertNotEquals(FontWeight.Bold, fontWeightOf(checkNotNull(state.stops[1].name)))

        // Sin códigos de parada, ids internos de línea ni de itinerario.
        state.stops.forEach { compose.onNodeWithText(it.stopId).assertDoesNotExist() }
        state.itineraries.forEach { compose.onNodeWithText(it.id, substring = true).assertDoesNotExist() }
        assertNoInternalLineIds()
    }

    @Test
    fun recorridoSinInversoOcultaElBotonYLaHojaSeAbreDesdeLaTarjeta() {
        val state = lineDetailState(index, "17", 3, emptySet())
        var selected: Int? = null
        setDetail(state) { selected = it }

        compose.onNodeWithTag(LINE_ITINERARY_REVERSE_TAG).assertDoesNotExist()
        compose.onNodeWithTag(LINE_ITINERARY_SELECTOR_TAG).performClick()
        compose.waitForIdle()
        compose.onNodeWithTag(LINE_ITINERARY_PICKER_TAG).assertExists()
        compose.onNodeWithText("Gros").performClick()
        assertEquals(1, selected)
    }

    @Test
    fun listaDeRadioAgrupaPorDestinoYDistingueConOrigen() {
        val state = lineDetailState(index, "14", 0, emptySet())
        var selected: Int? = null
        compose.setContent {
            BusDonostiaTheme {
                ItineraryPickerContent(groups = state.groups, selected = state.selected, onSelect = { selected = it })
            }
        }
        val res = context.resources

        // Grupo con dos recorridos: cabecera + «Desde X · N paradas».
        compose.onNodeWithText("Bidebieta").assertIsDisplayed()
        val fromPlaza = res.getQuantityString(R.plurals.lines_itinerary_from, 15, "Gipuzkoa Plaza", 15)
        val fromPinudi = res.getQuantityString(R.plurals.lines_itinerary_from, 12, "Pinudi/ Pinares - Mirakruz 14", 12)
        compose.onNodeWithText(fromPlaza).assertIsSelected()
        compose.onNodeWithText(fromPinudi).assertIsNotSelected()
        // Destinos con un solo recorrido: una fila con su nombre, sin «desde».
        compose.onNodeWithText("Anoeta (Fútbol)").assertIsNotSelected()
        compose.onNodeWithText("Zubiaurre - Bidebieta").assertIsDisplayed()

        compose.onNodeWithText(fromPinudi).performClick()
        assertEquals(4, selected)
    }

    @Test
    fun recorridoSinParadasMuestraEstadoVacioPropio() {
        val state = lineDetailState(index, "B1", 1, emptySet())
        setDetail(state)
        compose.onNodeWithText(context.getString(R.string.lines_itinerary_empty_title)).assertIsDisplayed()
        compose.onNodeWithTag(LINE_ITINERARY_REVERSE_TAG).assertDoesNotExist()
    }

    @Test
    fun nombresSuciosDelCatalogoSeVenNormalizadosEnSelectorYTimeline() {
        val res = context.resources
        // 45: el origen «Estaciones- Renfe- Bus- Geltokiak» es un nombre de parada sucio.
        val state = lineDetailState(index, "45", 0, emptySet())
        assertEquals("Estaciones- Renfe- Bus- Geltokiak", state.options[0].origin)
        setDetail(state)

        val shownOrigin = "Estaciones - Renfe - Bus - Geltokiak"
        compose.onNodeWithText(res.getQuantityString(R.plurals.lines_itinerary_route, 21, shownOrigin, "Antiguo - Uniber - Etxadi", 21))
            .assertIsDisplayed()
        // Timeline: el mismo nombre normalizado, y en negrita por ser el origen.
        assertEquals(FontWeight.Bold, fontWeightOf(shownOrigin))
        compose.onNodeWithText("Estaciones- Renfe- Bus- Geltokiak", substring = true).assertDoesNotExist()
    }

    @Test
    fun destinoSucioEnSelectorYListaDeRadioSinTocarElEstado() {
        // 14/4: destino «BIdebieta»; se agrupa con «Bidebieta» por el texto crudo (sin tildes ni mayúsculas).
        val state = lineDetailState(index, "14", 4, emptySet())
        assertEquals("BIdebieta", state.options[4].destination)
        val res = context.resources
        compose.setContent {
            BusDonostiaTheme {
                CompositionLocalProvider(LocalReducedMotion provides true) {
                    LineDetailContentView(
                        lineId = "14",
                        state = state,
                        onBack = {},
                        onSelectDirection = {},
                        onToggleStar = {},
                        onOpenStop = { _, _, _ -> },
                    )
                }
            }
        }
        compose.onNodeWithText(
            res.getQuantityString(R.plurals.lines_itinerary_route, 12, "Pinudi/ Pinares - Mirakruz 14", "Bidebieta", 12),
        ).assertIsDisplayed()
        compose.onNodeWithText("BIdebieta", substring = true).assertDoesNotExist()
        assertTrue(state.groups.any { group -> group.options.map { it.index } == listOf(0, 4) })
    }

    @Test
    fun listaDeLineasPintaElNombreNormalizado() {
        // La 25 empieza por «Benta Berri - Añorga - Belartza» (limpio); se fuerza un nombre sucio del catálogo.
        val row = LineRow("25", listOf("BentaBerri-Berio-Añorga-Belartza"), night = false, starred = false)
        setLines(LinesUiState(catalogReady = true, rows = listOf(row)))
        compose.onNodeWithText("Benta Berri-Berio-Añorga-Belartza").assertIsDisplayed()
        compose.onNodeWithText(row.destinations.first()).assertDoesNotExist()
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun linea38PartePorSeparadoresSinCortarPalabrasYBuscadorEsBreveEnLosTresIdiomas() {
        val route38 = "Larratxo-Altza-Eskalantegi-Molinao"
        val state38 = lineDetailState(index, "38", 0, emptySet())
        val row38 = LineRow("38", listOf(route38), night = false, starred = false)
        val narrowConfig = Configuration(context.resources.configuration).apply { fontScale = 1.3f }
        val narrowContext = context.createConfigurationContext(narrowConfig)

        compose.setContent {
            CompositionLocalProvider(
                LocalContext provides narrowContext,
                LocalConfiguration provides narrowConfig,
                LocalDensity provides Density(LocalDensity.current.density, 1.3f),
                LocalReducedMotion provides true,
            ) {
                BusDonostiaTheme {
                    Box(Modifier.width(320.dp)) {
                        LinesContentView(
                            state = LinesUiState(catalogReady = true, rows = listOf(row38)),
                            onQueryChange = {},
                            onFilterChange = {},
                            onOpenLine = {},
                            onToggleStar = {},
                        )
                    }
                }
            }
        }

        val cardNode = compose.onNodeWithText(route38, useUnmergedTree = true).assertIsDisplayed()
        assertEquals(route38, cardNode.fetchSemanticsNode().config[SemanticsProperties.Text].single().text)
        val cardLayouts = mutableListOf<TextLayoutResult>()
        cardNode.fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action?.invoke(cardLayouts)
        assertCleanSeparatorBreaks(cardLayouts.single())

        // El hint corto de Líneas cabe en una sola línea en ES/EU/EN sin ejemplos parentéticos.
        for (tag in listOf("es", "eu", "en")) {
            val localized = context.createConfigurationContext(
                Configuration(context.resources.configuration).apply { setLocale(Locale.forLanguageTag(tag)) },
            )
            val hint = localized.getString(R.string.lines_search_hint)
            assertFalse("El hint de Líneas ($tag) no debe incluir paréntesis: $hint", hint.contains("("))
            assertTrue("El hint de Líneas ($tag) debe ser breve: $hint", hint.length <= 24)
        }

        // Comprobación en detalle de línea 38 (cabecera).
        assertEquals(route38, state38.line?.destinations?.first())
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun detalleDeLinea38ParteCabeceraYSelectorPorSeparadoresSinCortarPalabras() {
        val route38 = "Larratxo-Altza-Eskalantegi-Molinao"
        val state38 = lineDetailState(index, "38", 0, emptySet())
        val narrowConfig = Configuration(context.resources.configuration).apply { fontScale = 1.3f }
        val narrowContext = context.createConfigurationContext(narrowConfig)

        compose.setContent {
            CompositionLocalProvider(
                LocalContext provides narrowContext,
                LocalConfiguration provides narrowConfig,
                LocalDensity provides Density(LocalDensity.current.density, 1.3f),
                LocalReducedMotion provides true,
            ) {
                BusDonostiaTheme {
                    Box(Modifier.width(320.dp)) {
                        LineDetailContentView(
                            lineId = "38",
                            state = state38,
                            onBack = {},
                            onSelectDirection = {},
                            onToggleStar = {},
                            onOpenStop = { _, _, _ -> },
                        )
                    }
                }
            }
        }

        val headerNode = compose.onNodeWithText(route38, useUnmergedTree = true).assertIsDisplayed()
        assertEquals(route38, headerNode.fetchSemanticsNode().config[SemanticsProperties.Text].single().text)
        val headerLayouts = mutableListOf<TextLayoutResult>()
        headerNode.fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action?.invoke(headerLayouts)
        assertCleanSeparatorBreaks(headerLayouts.single())

        val selectorText = narrowContext.resources.getQuantityString(
            R.plurals.lines_itinerary_route,
            state38.options[0].stopCount,
            state38.options[0].origin,
            route38,
            state38.options[0].stopCount,
        )
        val selectorNode = compose.onNodeWithText(selectorText, useUnmergedTree = true).assertIsDisplayed()
        val selectorLayouts = mutableListOf<TextLayoutResult>()
        selectorNode.fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action?.invoke(selectorLayouts)
        assertCleanSeparatorBreaks(selectorLayouts.single())
    }

    private fun assertCleanSeparatorBreaks(layout: TextLayoutResult) {
        val text = layout.layoutInput.text.text
        fun isBreakChar(c: Char) = c.isWhitespace() || c == '\u200B' || c in "-–—/"
        assertTrue("La ruta larga debe ocupar al menos 2 líneas en 320 dp a 1.3x", layout.lineCount >= 2)
        for (line in 1 until layout.lineCount) {
            val start = layout.getLineStart(line)
            val prev = text[start - 1]
            val next = text[start]
            assertTrue(
                "Salto limpio solo tras separador/espacio: '${text.take(start)}' | '${text.drop(start)}'",
                isBreakChar(prev) && next !in "-–—/",
            )
        }
    }
}
