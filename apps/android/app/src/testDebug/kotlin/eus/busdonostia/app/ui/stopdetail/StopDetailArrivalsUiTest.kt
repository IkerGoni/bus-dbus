package eus.busdonostia.app.ui.stopdetail

import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.LocaleList
import android.view.View
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import eus.busdonostia.app.R
import eus.busdonostia.app.domain.AlertRule
import eus.busdonostia.app.domain.Arrival
import eus.busdonostia.app.domain.ArrivalRow
import eus.busdonostia.app.domain.ArrivalSource
import eus.busdonostia.app.domain.ArrivalsView
import eus.busdonostia.app.domain.DegradedReason
import eus.busdonostia.app.domain.UNKNOWN_DESTINATION
import eus.busdonostia.app.ui.alerts.AlertEditorRequest
import eus.busdonostia.app.ui.components.ArrivalEtaCell
import eus.busdonostia.app.ui.components.LineBadge
import eus.busdonostia.app.ui.components.LocalReducedMotion
import eus.busdonostia.app.ui.components.TransitSelectableChip
import eus.busdonostia.app.ui.components.clockOf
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
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class StopDetailArrivalsUiTest {
    @get:Rule
    val compose = createComposeRule()

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    private fun localizedContext(language: String, fontScale: Float = 1f): Context =
        context.createConfigurationContext(
            Configuration(context.resources.configuration).apply {
                setLocales(LocaleList(Locale.forLanguageTag(language)))
                this.fontScale = fontScale
            },
        )

    private fun assertSingleLineFits(label: String) {
        val node = compose.onNodeWithText(label, useUnmergedTree = true).assertIsDisplayed()
        val layouts = mutableListOf<TextLayoutResult>()
        node.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        assertTrue("$label sin TextLayoutResult", layouts.isNotEmpty())
        layouts.forEach { layout ->
            val input = layout.layoutInput
            assertEquals("$label no debe partirse en varias líneas", 1, layout.lineCount)
            assertFalse("$label desborda en vertical", layout.didOverflowHeight)
            assertEquals("$label se corta", input.text.length, layout.getLineEnd(0))
            assertFalse("$label termina en puntos suspensivos", layout.isLineEllipsized(0))
            val measured = TextMeasurer(input.fontFamilyResolver, input.density, input.layoutDirection)
                .measure(
                    text = input.text,
                    style = input.style,
                    overflow = input.overflow,
                    softWrap = input.softWrap,
                    maxLines = input.maxLines,
                    placeholders = input.placeholders,
                    constraints = Constraints(maxWidth = layout.size.width, maxHeight = layout.size.height),
                )
            assertFalse("$label desborda visualmente ${layout.size}", measured.hasVisualOverflow)
        }
    }

    @Test
    fun `aviso de Dbus y estado vacio en ArrivalsStatus no se solapan`() {
        val notice = "Desvío por obras en Boulevard"
        compose.setContent {
            BusDonostiaTheme {
                CompositionLocalProvider(LocalReducedMotion provides true) {
                    Column {
                        ArrivalsStatus(
                            view = ArrivalsView.Empty(notice = notice),
                        )
                    }
                }
            }
        }

        val banner = compose.onNodeWithText(context.getString(R.string.stop_notice, notice)).getBoundsInRoot()
        val emptyTitle = compose.onNodeWithText(context.getString(R.string.stop_empty_title)).getBoundsInRoot()

        assertTrue("El mensaje vacío debe quedar debajo del banner de aviso", emptyTitle.top >= banner.bottom)
    }

    @Test
    fun `llegadas de 83 y 113 minutos muestran hora del movil en vez de minutos crudos`() {
        val fetched = 1_700_000_000_000L
        val first = Arrival("28", "32", "Ospitaleak", 83, "12:59", ArrivalSource.SCHEDULED, fetched, null)
        val second = first.copy(minutesAtFetch = 113, clockTime = "13:29")
        compose.setContent {
            BusDonostiaTheme {
                Column {
                    ArrivalEtaCell(ArrivalRow("first", first, 83), next = null)
                    ArrivalEtaCell(ArrivalRow("second", second, 113), next = null)
                }
            }
        }

        // Con reloj del móvil (P2-1), un clockTime de Dbus desfasado se ignora y se calcula desde fetchedAt + minutos.
        compose.onNodeWithText(clockOf(fetched + 83 * 60_000L)).assertExists()
        compose.onNodeWithText(clockOf(fetched + 113 * 60_000L)).assertExists()
        compose.onNodeWithText(context.getString(R.string.arrival_scheduled_relative, 1, 23)).assertExists()
        compose.onNodeWithText(context.getString(R.string.arrival_scheduled_relative, 1, 53)).assertExists()
        compose.onNodeWithText(context.getString(R.string.minutes_short, 83)).assertDoesNotExist()
        compose.onNodeWithText(context.getString(R.string.minutes_short, 113)).assertDoesNotExist()
    }

    @Test
    fun `cambiar a datos antiguos conserva la posicion de la llegada y permite reintentar`() {
        val fetched = 1_700_000_000_000L
        val arrival = Arrival("28", "32", "Ospitaleak", 3, "10:15", ArrivalSource.LIVE, fetched, null)
        val live = StopDetailUiState(
            stopId = "1281",
            name = "Boulevard",
            view = ArrivalsView.Live(listOf(arrival), null, fetched),
            rows = listOf(ArrivalRow("first", arrival, 3)),
        )
        val state = mutableStateOf(live)
        var retries = 0
        compose.setContent {
            BusDonostiaTheme {
                CompositionLocalProvider(LocalReducedMotion provides true) {
                    StopDetailContent(
                        state = state.value,
                        highlightLine = null,
                        sharedOrigin = null,
                        hasDirections = false,
                        onBack = {},
                        onOpenDirections = {},
                        onToggleStopStar = {},
                        onSelectLine = {},
                        onRefresh = { retries++ },
                        onOpenAlertEditor = {},
                    )
                }
            }
        }

        val destination = compose.onNodeWithText(arrival.destination)
        val initialTop = destination.getBoundsInRoot().top
        compose.runOnIdle {
            state.value = live.copy(
                view = ArrivalsView.Degraded(DegradedReason.STALE, listOf(arrival), null, fetched),
            )
        }
        assertEquals(initialTop, destination.getBoundsInRoot().top)
        val retry = compose.onNodeWithText(context.getString(R.string.retry))
        val retryBounds = retry.getBoundsInRoot()
        assertTrue(retryBounds.bottom - retryBounds.top >= 48.dp)
        retry.performClick()
        compose.runOnIdle { assertEquals(1, retries) }
    }

    @Test
    fun `lista uniforme sin heroe ni encabezados redundantes ni OSM ni stopId`() {
        val fetched = 1_700_000_000_000L
        val a1 = Arrival("28", "32", "Ospitaleak", 3, "10:15", ArrivalSource.LIVE, fetched, null)
        val a2 = Arrival("5", "5", "BentaBerri-Berio-Añorga-Belartza", 9, "10:21", ArrivalSource.SCHEDULED, fetched, null)
        val state = StopDetailUiState(
            stopId = "1281",
            name = "Estaciones- Renfe- Bus- Geltokiak",
            lat = 43.32,
            lon = -1.98,
            lineIds = listOf("28", "5"),
            view = ArrivalsView.Live(listOf(a1, a2), null, fetched),
            rows = listOf(ArrivalRow("r1", a1, 3), ArrivalRow("r2", a2, 9)),
            lastUpdatedMs = fetched,
        )

        compose.setContent {
            BusDonostiaTheme {
                CompositionLocalProvider(LocalReducedMotion provides true) {
                    StopDetailContent(
                        state = state,
                        highlightLine = null,
                        sharedOrigin = null,
                        hasDirections = false,
                        onBack = {},
                        onOpenDirections = {},
                        onToggleStopStar = {},
                        onSelectLine = {},
                        onRefresh = {},
                        onOpenAlertEditor = {},
                    )
                }
            }
        }

        // Nombres normalizados al pintar y sin stopId ni cabeceras redundantes ni OSM.
        compose.onNodeWithText("Estaciones - Renfe - Bus - Geltokiak").assertExists()
        compose.onNodeWithText("Ospitaleak").assertExists()
        compose.onNodeWithText("Benta Berri-Berio-Añorga-Belartza").assertExists()
        compose.onNodeWithText(context.getString(R.string.stop_diagnostic_updated, clockOf(fetched))).assertExists()
        compose.onNodeWithContentDescription(context.getString(R.string.refresh)).assertExists()
        compose.onNodeWithTag("first-arrival-row").assertExists()

        compose.onNodeWithText(context.getString(R.string.stop_next_bus)).assertDoesNotExist()
        compose.onNodeWithText(context.getString(R.string.stop_next_arrivals)).assertDoesNotExist()
        compose.onNodeWithText(context.getString(R.string.stop_following_arrivals)).assertDoesNotExist()
        compose.onNodeWithText("OpenStreetMap", substring = true).assertDoesNotExist()
        compose.onNodeWithText("1281", substring = true).assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "w360dp-h800dp-mdpi")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `columna ETA intrinseca sin desbordamiento ni texto de fuente en ingles a 1_3x`() {
        val fetched = 1_700_000_000_000L
        val enContext = localizedContext("en", fontScale = 1.3f)
        val arriving = Arrival("28", "32", "BentaBerri-Berio-Añorga-Belartza", 1, null, ArrivalSource.LIVE, fetched, null)
        val missed = Arrival("5", "5", "BentaBerri-Berio-Añorga-Belartza", 3, null, ArrivalSource.LIVE, fetched, null)
        val missedNext = Arrival("5", "5", "BentaBerri-Berio-Añorga-Belartza", 14, null, ArrivalSource.SCHEDULED, fetched, null)
        val distant = Arrival("26", "26", "BentaBerri-Berio-Añorga-Belartza", 83, null, ArrivalSource.SCHEDULED, fetched, null)
        val state = StopDetailUiState(
            stopId = "1281",
            name = "Boulevard 15",
            lineIds = listOf("28", "5", "26"),
            view = ArrivalsView.Live(listOf(arriving, missed, missedNext, distant), null, fetched),
            rows = listOf(
                ArrivalRow("r-arriving", arriving, 1),
                ArrivalRow("r-missed", missed, 3),
                ArrivalRow("r-next", missedNext, 14),
                ArrivalRow("r-distant", distant, 83),
            ),
            walkMinutes = 7,
            lastUpdatedMs = fetched,
        )

        compose.setContent {
            CompositionLocalProvider(
                LocalContext provides enContext,
                LocalResources provides enContext.resources,
                LocalConfiguration provides enContext.resources.configuration,
                LocalDensity provides Density(enContext),
            ) {
                BusDonostiaTheme {
                    CompositionLocalProvider(LocalReducedMotion provides true) {
                        Surface(Modifier.requiredSize(360.dp, 800.dp)) {
                            StopDetailContent(
                                state = state,
                                highlightLine = null,
                                sharedOrigin = null,
                                hasDirections = false,
                                onBack = {},
                                onOpenDirections = {},
                                onToggleStopStar = {},
                                onSelectLine = {},
                                onRefresh = {},
                                onOpenAlertEditor = {},
                            )
                        }
                    }
                }
            }
        }

        // Ninguna etiqueta de la columna ETA se parte ni desborda en EN a 1.3x.
        assertSingleLineFits(enContext.getString(R.string.arrival_arriving))
        assertSingleLineFits(enContext.getString(R.string.arrival_next_minutes, 14))
        assertSingleLineFits(clockOf(fetched + 83 * 60_000L))
        assertSingleLineFits(enContext.getString(R.string.hours_minutes_short, 1, 23))

        // Fuentes GPS y horario accesibles por icono con descripción, sin palabra visible en filas.
        assertEquals(2, compose.onAllNodesWithContentDescription(enContext.getString(R.string.source_live)).fetchSemanticsNodes().size)
        assertEquals(2, compose.onAllNodesWithContentDescription(enContext.getString(R.string.source_scheduled)).fetchSemanticsNodes().size)
        compose.onNodeWithText(enContext.getString(R.string.source_live), substring = true).assertDoesNotExist()
        compose.onNodeWithText(enContext.getString(R.string.source_scheduled), substring = true).assertDoesNotExist()
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `enfasis de color solo en llegadas alcanzables de 5 minutos o menos y mantiene siguiente al perder bus`() {
        val fetched = 1_700_000_000_000L
        val five = Arrival("28", "32", "Ospitaleak", 5, null, ArrivalSource.LIVE, fetched, null)
        val six = Arrival("5", "5", "Benta Berri", 6, null, ArrivalSource.LIVE, fetched, null)
        val missed = Arrival("26", "26", "Martutene", 3, null, ArrivalSource.LIVE, fetched, null)
        val missedNext = Arrival("26", "26", "Martutene", 16, null, ArrivalSource.SCHEDULED, fetched, null)
        var primary = Color.Unspecified
        var onSurface = Color.Unspecified
        var onSurfaceVariant = Color.Unspecified

        compose.setContent {
            BusDonostiaTheme {
                CompositionLocalProvider(LocalReducedMotion provides true) {
                    val scheme = MaterialTheme.colorScheme
                    SideEffect {
                        primary = scheme.primary
                        onSurface = scheme.onSurface
                        onSurfaceVariant = scheme.onSurfaceVariant
                    }
                    Column {
                        StopDetailEtaCell(ArrivalRow("r5", five, 5), next = null, walkMinutes = 2)
                        StopDetailEtaCell(ArrivalRow("r6", six, 6), next = null, walkMinutes = 2)
                        StopDetailEtaCell(ArrivalRow("r3", missed, 3), next = ArrivalRow("r16", missedNext, 16), walkMinutes = 8)
                    }
                }
            }
        }

        fun digitsColor(digits: String): Color {
            val layouts = mutableListOf<TextLayoutResult>()
            compose.onNodeWithText(digits, useUnmergedTree = true)
                .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            return layouts.single().layoutInput.style.color
        }

        assertEquals("5 min alcanzable debe enfatizarse con primary", primary, digitsColor("5"))
        assertEquals("6 min no debe enfatizarse", onSurface, digitsColor("6"))
        assertEquals("3 min inalcanzable a pie se atenúa a onSurfaceVariant", onSurfaceVariant, digitsColor("3"))
        compose.onNodeWithText(context.getString(R.string.arrival_next_minutes, 16)).assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w360dp-h640dp-mdpi")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `filtros se ocultan con una linea y muestran anillo de seleccion sin doble caja ni atenuacion`() {
        val fetched = 1_700_000_000_000L
        val a28 = Arrival("28", "32", "Ospitaleak", 8, null, ArrivalSource.LIVE, fetched, null)
        val state = mutableStateOf(
            StopDetailUiState(
                stopId = "1281",
                name = "Boulevard 15",
                lineIds = listOf("28"),
                view = ArrivalsView.Live(listOf(a28), null, fetched),
                rows = listOf(ArrivalRow("r28", a28, 8)),
            ),
        )
        val selections = mutableListOf<String?>()
        lateinit var renderedView: View
        var primary = Color.Unspecified
        var background = Color.Unspecified

        compose.setContent {
            BusDonostiaTheme {
                CompositionLocalProvider(LocalReducedMotion provides true) {
                    val colors = MaterialTheme.colorScheme
                    val view = LocalView.current
                    SideEffect {
                        renderedView = view
                        primary = colors.primary
                        background = colors.background
                    }
                    Surface(Modifier.requiredSize(360.dp, 640.dp), color = colors.background) {
                        StopDetailContent(
                            state = state.value,
                            highlightLine = null,
                            sharedOrigin = null,
                            hasDirections = false,
                            onBack = {},
                            onOpenDirections = {},
                            onToggleStopStar = {},
                            onSelectLine = {
                                selections += it
                                state.value = state.value.copy(selectedLine = it)
                            },
                            onRefresh = {},
                            onOpenAlertEditor = {},
                        )
                    }
                }
            }
        }

        // Con una sola línea no se muestra la barra de filtros (el badge de la fila no es clicable).
        compose.onNodeWithText(context.getString(R.string.filter_all)).assertDoesNotExist()
        compose.onNode(
            hasClickAction() and hasContentDescription(context.getString(R.string.a11y_line, "28")),
        ).assertDoesNotExist()

        // Con dos líneas aparecen filtros; seleccionar 28 marca anillo y no atenúa la 5.
        compose.runOnIdle {
            state.value = state.value.copy(lineIds = listOf("28", "5"), selectedLine = null)
        }
        compose.onNodeWithText(context.getString(R.string.filter_all)).assertIsDisplayed().assertIsSelected()
        val line28Filter = compose.onNode(
            hasClickAction() and hasContentDescription(context.getString(R.string.a11y_line, "28")),
        ).assertIsDisplayed().assertIsNotSelected()
        val line5Filter = compose.onNode(
            hasClickAction() and hasContentDescription(context.getString(R.string.a11y_line, "5")),
        ).assertIsDisplayed().assertIsNotSelected()

        // Capturar píxeles del badge 5 antes y después de seleccionar 28 para verificar cero atenuación y sin doble caja.
        fun captureNode(nodeBounds: androidx.compose.ui.geometry.Rect): Triple<IntArray, Int, Int> = compose.runOnIdle {
            val w = nodeBounds.width.toInt().coerceAtLeast(1)
            val h = nodeBounds.height.toInt().coerceAtLeast(1)
            val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            canvas.translate(-nodeBounds.left, -nodeBounds.top)
            renderedView.draw(canvas)
            val pixels = IntArray(w * h).also {
                bitmap.getPixels(it, 0, w, 0, 0, w, h)
                bitmap.recycle()
            }
            Triple(pixels, w, h)
        }

        val (line5Before, w5, h5) = captureNode(line5Filter.fetchSemanticsNode().boundsInRoot)
        // Sin seleccionar: toda la banda del contenedor antiguo (fuera de badge/anillo y bajo el scrim) es fondo limpio.
        val line5Outer = outerContainerBandColors(line5Before, w5, h5)
        assertTrue(
            "El badge sin seleccionar no debe tener contenedor de chip debajo: $line5Outer",
            line5Outer.all { it == background },
        )

        line28Filter.performClick()
        assertEquals(listOf<String?>("28"), selections)
        line28Filter.assertIsSelected()
        line5Filter.assertIsNotSelected()

        val (line28SelectedPixels, w28, h28) = captureNode(line28Filter.fetchSemanticsNode().boundsInRoot)
        assertTrue(
            "El filtro seleccionado debe dibujar el anillo de 2 dp en color primary",
            line28SelectedPixels.count { Color(it) == primary } >= 24,
        )
        assertTrue(
            "Incluso seleccionado, fuera del anillo de 2 dp no hay caja de chip",
            outerContainerBandColors(line28SelectedPixels, w28, h28).all { it == background },
        )
        val (line5After, _, _) = captureNode(line5Filter.fetchSemanticsNode().boundsInRoot)
        assertTrue(
            "El badge no seleccionado no debe atenuarse al seleccionar otra línea",
            line5Before.contentEquals(line5After),
        )

        // Volver a tocar 28 limpia la selección a Todas.
        line28Filter.performClick()
        assertEquals(listOf("28", null), selections)
    }

    @Test
    @Config(qualifiers = "w360dp-h640dp-mdpi")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `sonda visual discrimina el contenedor redondeado del chip antiguo frente al badge sin doble caja`() {
        lateinit var renderedView: View
        var background = Color.Unspecified

        compose.setContent {
            BusDonostiaTheme {
                CompositionLocalProvider(LocalReducedMotion provides true) {
                    val colors = MaterialTheme.colorScheme
                    val view = LocalView.current
                    SideEffect {
                        renderedView = view
                        background = colors.background
                    }
                    Surface(Modifier.requiredSize(360.dp, 640.dp), color = colors.background) {
                        Box(Modifier.padding(DesignTokens.spacingLg)) {
                            TransitSelectableChip(
                                selected = false,
                                lineFilter = true,
                                onClick = {},
                                label = { LineBadge("5", size = DesignTokens.lineBadgeChipSize) },
                            )
                        }
                    }
                }
            }
        }

        val oldChip = compose.onNode(
            hasClickAction() and hasContentDescription(context.getString(R.string.a11y_line, "5")),
        ).assertIsDisplayed()
        val bounds = oldChip.fetchSemanticsNode().boundsInRoot
        val w = bounds.width.toInt().coerceAtLeast(1)
        val h = bounds.height.toInt().coerceAtLeast(1)
        val pixels = compose.runOnIdle {
            val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            canvas.translate(-bounds.left, -bounds.top)
            renderedView.draw(canvas)
            IntArray(w * h).also {
                bitmap.getPixels(it, 0, w, 0, 0, w, h)
                bitmap.recycle()
            }
        }

        // La misma sonda que pasa en LineFilterBadge DEBE detectar el contenedor del chip antiguo (sin falso positivo).
        val oldOuter = outerContainerBandColors(pixels, w, h)
        assertFalse(
            "La sonda debe rechazar el contenedor redondeado de TransitSelectableChip",
            oldOuter.all { it == background },
        )
        assertTrue(
            "Todos los píxeles de las bandas medias deben quedar dentro del contenedor/borde del chip antiguo",
            oldOuter.all { it != background },
        )
    }

    /**
     * Muestrea las bandas media-izquierda (`x=0..4, y=h/2`), media-derecha (`x=w-5..w-1, y=h/2`)
     * y media-inferior (`x=w/2, y=h-5..h-1`) del target táctil de 48×48 dp (mdpi):
     * - 100 % dentro del rectángulo redondeado de 8 dp del antiguo `TransitSelectableChip` (lejos de sus esquinas).
     * - 100 % fuera del `LineBadge` (28 dp → `[10..38)`) y de su anillo de 2 dp (`[6..42)`).
     * - 100 % por debajo del scrim superior de 12 dp de `ScreenChrome`.
     */
    private fun outerContainerBandColors(pixels: IntArray, width: Int, height: Int): List<Color> {
        val midX = width / 2
        val midY = height / 2
        val samples = ArrayList<Color>(15)
        for (offset in 0..4) {
            samples += Color(pixels[midY * width + offset])
            samples += Color(pixels[midY * width + (width - 1 - offset)])
            samples += Color(pixels[(height - 1 - offset) * width + midX])
        }
        return samples
    }

    @Test
    fun `aviso activo por linea muestra campana y pildora en primera fila y conserva destino crudo al crear`() {
        val fetched = 1_700_000_000_000L
        val rawDestination = "BentaBerri-Berio-Añorga-Belartza"
        val normalizedDestination = "Benta Berri-Berio-Añorga-Belartza"
        val a5First = Arrival("5", "5", "Benta Berri", 4, null, ArrivalSource.LIVE, fetched, null)
        val a5Second = Arrival("5", "5", "Benta Berri", 16, null, ArrivalSource.SCHEDULED, fetched, null)
        val a28 = Arrival("28", "32", rawDestination, 9, null, ArrivalSource.LIVE, fetched, null)
        val activeRule5 = AlertRule("rule-5", "1281", "Boulevard 15", "5", "Benta Berri", 12, true, fetched)
        val requests = mutableListOf<AlertEditorRequest>()
        val state = StopDetailUiState(
            stopId = "1281",
            name = "Boulevard 15",
            lineIds = listOf("5", "28"),
            view = ArrivalsView.Live(listOf(a5First, a28, a5Second), null, fetched),
            rows = listOf(
                ArrivalRow("r5-1", a5First, 4),
                ArrivalRow("r28", a28, 9),
                ArrivalRow("r5-2", a5Second, 16),
            ),
            activeAlertsByLine = mapOf("5" to activeRule5),
        )

        compose.setContent {
            BusDonostiaTheme {
                CompositionLocalProvider(LocalReducedMotion provides true) {
                    StopDetailContent(
                        state = state,
                        highlightLine = null,
                        sharedOrigin = null,
                        hasDirections = false,
                        onBack = {},
                        onOpenDirections = {},
                        onToggleStopStar = {},
                        onSelectLine = {},
                        onRefresh = {},
                        onOpenAlertEditor = { requests += it },
                    )
                }
            }
        }

        // Solo la primera llegada de la línea 5 muestra la píldora, con la antelación real (12 min).
        assertEquals(1, compose.onAllNodesWithTag("active-alert-pill", useUnmergedTree = true).fetchSemanticsNodes().size)
        compose.onNodeWithText(context.getString(R.string.minutes_short, 12)).assertIsDisplayed().performClick()
        assertEquals(AlertEditorRequest.Edit("rule-5"), requests.last())

        // Ambas filas de la línea 5 abren Edit(rule-5).
        val editButtons = compose.onAllNodesWithContentDescription(
            context.getString(R.string.a11y_edit_alert_for_arrival, "5", "Benta Berri"),
        )
        assertEquals(2, editButtons.fetchSemanticsNodes().size)
        editButtons[1].performClick()
        assertEquals(AlertEditorRequest.Edit("rule-5"), requests.last())

        // La línea 28 sin aviso muestra el destino normalizado pero entrega el destino crudo en New.
        compose.onNodeWithText(normalizedDestination).assertIsDisplayed()
        compose.onNodeWithText(rawDestination).assertDoesNotExist()
        compose.onNodeWithContentDescription(
            context.getString(R.string.a11y_alert_for_arrival, "28", normalizedDestination),
        ).performClick()
        val created = requests.last() as AlertEditorRequest.New
        assertEquals("1281", created.stopId)
        assertEquals("28", created.lineId)
        assertEquals(rawDestination, created.destination)
        assertEquals(rawDestination, created.target?.arrival?.destination)
    }

    @Test
    fun `aviso activo con destino rellena solo filas compatibles y otro sentido queda en contorno para crear`() {
        val fetched = 1_700_000_000_000L
        val rawTarget = "BentaBerri-Berio-Añorga-Belartza"
        val normalizedTarget = "Benta Berri-Berio-Añorga-Belartza"
        val opposite = Arrival("5", "5", "Boulevard", 8, null, ArrivalSource.LIVE, fetched, null)
        val matchFirst = Arrival("5", "5", rawTarget, 9, null, ArrivalSource.LIVE, fetched, null)
        val matchSecond = Arrival("5", "5", rawTarget, 18, null, ArrivalSource.SCHEDULED, fetched, null)
        val activeRule5 = AlertRule("rule-5-benta", "1281", "Boulevard 15", "5", rawTarget, 12, true, fetched)
        val requests = mutableListOf<AlertEditorRequest>()
        val state = StopDetailUiState(
            stopId = "1281",
            name = "Boulevard 15",
            lineIds = listOf("5", "28"),
            view = ArrivalsView.Live(listOf(opposite, matchFirst, matchSecond), null, fetched),
            rows = listOf(
                ArrivalRow("r5-opp", opposite, 8),
                ArrivalRow("r5-m1", matchFirst, 9),
                ArrivalRow("r5-m2", matchSecond, 18),
            ),
            activeAlertsByLine = mapOf("5" to activeRule5),
        )

        compose.setContent {
            BusDonostiaTheme {
                CompositionLocalProvider(LocalReducedMotion provides true) {
                    StopDetailContent(
                        state = state,
                        highlightLine = null,
                        sharedOrigin = null,
                        hasDirections = false,
                        onBack = {},
                        onOpenDirections = {},
                        onToggleStopStar = {},
                        onSelectLine = {},
                        onRefresh = {},
                        onOpenAlertEditor = { requests += it },
                    )
                }
            }
        }

        // Exactamente una píldora («12 min»), alineada con la primera coincidencia y NO con Boulevard.
        val pills = compose.onAllNodesWithTag("active-alert-pill", useUnmergedTree = true).fetchSemanticsNodes()
        assertEquals(1, pills.size)
        val pillBounds = pills.single().boundsInRoot
        val boulevardBounds = compose.onNodeWithText("Boulevard").fetchSemanticsNode().boundsInRoot
        val matchBounds = compose.onAllNodesWithText(normalizedTarget).fetchSemanticsNodes().first().boundsInRoot
        assertTrue(
            "La píldora debe quedar debajo de Boulevard (en la fila compatible)",
            pillBounds.top > boulevardBounds.bottom,
        )
        assertTrue(
            "La píldora debe alinearse con la primera fila compatible",
            pillBounds.top >= matchBounds.top - 48f && pillBounds.bottom <= matchBounds.bottom + 48f,
        )

        // Iconos: 2 campanas rellenas para las filas compatibles y 1 en contorno para el otro destino.
        assertEquals(2, compose.onAllNodesWithTag("arrival-bell-active", useUnmergedTree = true).fetchSemanticsNodes().size)
        assertEquals(1, compose.onAllNodesWithTag("arrival-bell-create", useUnmergedTree = true).fetchSemanticsNodes().size)

        // Sentido contrario (`Boulevard`): anuncia Crear y abre New específico de esa fila (nunca Edit del otro destino).
        compose.onNodeWithContentDescription(
            context.getString(R.string.a11y_edit_alert_for_arrival, "5", "Boulevard"),
        ).assertDoesNotExist()
        compose.onNodeWithContentDescription(
            context.getString(R.string.a11y_alert_for_arrival, "5", "Boulevard"),
        ).performClick()
        val created = requests.last() as AlertEditorRequest.New
        assertEquals("1281", created.stopId)
        assertEquals("5", created.lineId)
        assertEquals("Boulevard", created.destination)
        assertEquals(8, created.target?.minutes)

        // Filas compatibles: anuncian Editar y abren Edit(rule-5-benta).
        val editButtons = compose.onAllNodesWithContentDescription(
            context.getString(R.string.a11y_edit_alert_for_arrival, "5", normalizedTarget),
        )
        assertEquals(2, editButtons.fetchSemanticsNodes().size)
        compose.onNodeWithText(context.getString(R.string.minutes_short, 12)).performClick()
        assertEquals(AlertEditorRequest.Edit("rule-5-benta"), requests.last())
        editButtons[1].performClick()
        assertEquals(AlertEditorRequest.Edit("rule-5-benta"), requests.last())
    }

    @Test
    @Config(qualifiers = "w360dp-h800dp-mdpi")
    fun `aviso sin fila compatible queda en contorno y Any o legado rellena todas las filas de su linea`() {
        val fetched = 1_700_000_000_000L
        val a5 = Arrival("5", "5", "Boulevard", 8, null, ArrivalSource.LIVE, fetched, null)
        val a28First = Arrival("28", "32", "Ospitaleak", 6, null, ArrivalSource.LIVE, fetched, null)
        val a28Second = Arrival("28", "32", "Boulevard", 15, null, ArrivalSource.SCHEDULED, fetched, null)
        val a26Legacy = Arrival("26", "26", "Martutene", 11, null, ArrivalSource.LIVE, fetched, null)
        val a13Paused = Arrival("13", "13", "Altza", 9, null, ArrivalSource.LIVE, fetched, null)
        val rule5NoMatch = AlertRule("rule-5-nomatch", "1281", "Boulevard 15", "5", "Benta Berri", 10, true, fetched)
        val rule28NoDest = AlertRule("rule-28-any", "1281", "Boulevard 15", "28", null, 7, true, fetched)
        val rule26Legacy = AlertRule("rule-26-legacy", "1281", "Boulevard 15", "26", UNKNOWN_DESTINATION, 12, true, fetched)
        val requests = mutableListOf<AlertEditorRequest>()
        val state = StopDetailUiState(
            stopId = "1281",
            name = "Boulevard 15",
            lineIds = listOf("5", "28", "26", "13"),
            view = ArrivalsView.Live(listOf(a5, a28First, a28Second, a26Legacy, a13Paused), null, fetched),
            rows = listOf(
                ArrivalRow("r5", a5, 8),
                ArrivalRow("r28-1", a28First, 6),
                ArrivalRow("r28-2", a28Second, 15),
                ArrivalRow("r26", a26Legacy, 11),
                ArrivalRow("r13", a13Paused, 9),
            ),
            // Línea 13 pausada/caducada no entra en activeAlertsByLine.
            activeAlertsByLine = mapOf("5" to rule5NoMatch, "28" to rule28NoDest, "26" to rule26Legacy),
        )

        compose.setContent {
            BusDonostiaTheme {
                CompositionLocalProvider(LocalReducedMotion provides true) {
                    StopDetailContent(
                        state = state,
                        highlightLine = null,
                        sharedOrigin = null,
                        hasDirections = false,
                        onBack = {},
                        onOpenDirections = {},
                        onToggleStopStar = {},
                        onSelectLine = {},
                        onRefresh = {},
                        onOpenAlertEditor = { requests += it },
                    )
                }
            }
        }

        // Línea 5 (destino Benta Berri sin fila compatible): sin píldora «10 min», contorno, anuncia Crear y abre New para Boulevard.
        compose.onNodeWithText(context.getString(R.string.minutes_short, 10)).assertDoesNotExist()
        compose.onNodeWithContentDescription(
            context.getString(R.string.a11y_edit_alert_for_arrival, "5", "Boulevard"),
        ).assertDoesNotExist()
        compose.onNodeWithContentDescription(
            context.getString(R.string.a11y_edit_alert_for_arrival, "5", "Benta Berri"),
        ).assertDoesNotExist()
        compose.onNodeWithContentDescription(
            context.getString(R.string.a11y_alert_for_arrival, "5", "Boulevard"),
        ).performClick()
        val req5 = requests.last() as AlertEditorRequest.New
        assertEquals("5", req5.lineId)
        assertEquals("Boulevard", req5.destination)

        // Línea 13 (pausada/caducada): contorno, anuncia Crear y abre New para Altza.
        compose.onNodeWithContentDescription(
            context.getString(R.string.a11y_alert_for_arrival, "13", "Altza"),
        ).performClick()
        val req13 = requests.last() as AlertEditorRequest.New
        assertEquals("13", req13.lineId)
        assertEquals("Altza", req13.destination)

        // Iconos: 3 activas (2 de L28 Any + 1 de L26 legado) y 2 contorno (L5 no coincidente + L13 sin activo).
        assertEquals(3, compose.onAllNodesWithTag("arrival-bell-active", useUnmergedTree = true).fetchSemanticsNodes().size)
        assertEquals(2, compose.onAllNodesWithTag("arrival-bell-create", useUnmergedTree = true).fetchSemanticsNodes().size)

        // Línea 28 (Any) y Línea 26 (marcador heredado): píldora en primera fila, etiqueta sin destino y Edit(id).
        assertEquals(2, compose.onAllNodesWithTag("active-alert-pill", useUnmergedTree = true).fetchSemanticsNodes().size)
        compose.onNodeWithText(context.getString(R.string.minutes_short, 7)).assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.minutes_short, 12)).assertIsDisplayed()
        val line28EditButtons = compose.onAllNodesWithContentDescription(
            context.getString(R.string.a11y_edit_alert_for_line, "28"),
        )
        assertEquals(2, line28EditButtons.fetchSemanticsNodes().size)
        line28EditButtons[0].performClick()
        assertEquals(AlertEditorRequest.Edit("rule-28-any"), requests.last())

        compose.onNodeWithContentDescription(
            context.getString(R.string.a11y_edit_alert_for_line, "26"),
        ).performClick()
        assertEquals(AlertEditorRequest.Edit("rule-26-legacy"), requests.last())
    }

    @Test
    fun `estado vacio filtrado ofrece aviso tonal y ver todas`() {
        val fetched = 1_700_000_000_000L
        val requests = mutableListOf<AlertEditorRequest>()
        val selected = mutableListOf<String?>()
        val state = StopDetailUiState(
            stopId = "1281",
            name = "Boulevard 15",
            lineIds = listOf("28", "5"),
            selectedLine = "28",
            view = ArrivalsView.Live(emptyList(), null, fetched),
            rows = emptyList(),
        )

        compose.setContent {
            BusDonostiaTheme {
                CompositionLocalProvider(LocalReducedMotion provides true) {
                    StopDetailContent(
                        state = state,
                        highlightLine = null,
                        sharedOrigin = null,
                        hasDirections = false,
                        onBack = {},
                        onOpenDirections = {},
                        onToggleStopStar = {},
                        onSelectLine = { selected += it },
                        onRefresh = {},
                        onOpenAlertEditor = { requests += it },
                    )
                }
            }
        }

        compose.onNodeWithText(context.getString(R.string.stop_line_empty, "28")).assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.stop_filtered_empty_alert)).performClick()
        assertEquals(listOf<AlertEditorRequest>(AlertEditorRequest.New(stopId = "1281", lineId = "28")), requests)
        compose.onNodeWithText(context.getString(R.string.stop_filtered_empty_show_all)).performClick()
        assertEquals(listOf<String?>(null), selected)
    }
}
