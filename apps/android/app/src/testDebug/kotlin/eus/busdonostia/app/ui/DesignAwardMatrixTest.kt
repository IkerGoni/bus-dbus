package eus.busdonostia.app.ui

import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.LocaleList
import android.view.View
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import eus.busdonostia.app.BusDonostiaApp
import eus.busdonostia.app.R
import eus.busdonostia.app.domain.AlertDraft
import eus.busdonostia.app.domain.Arrival
import eus.busdonostia.app.domain.ArrivalRow
import eus.busdonostia.app.domain.ArrivalSource
import eus.busdonostia.app.domain.ArrivalsView
import eus.busdonostia.app.domain.DegradedReason
import eus.busdonostia.app.ui.alerts.AlertEditContentView
import eus.busdonostia.app.ui.alerts.AlertEditUiState
import eus.busdonostia.app.ui.components.LocalBottomDockInset
import eus.busdonostia.app.ui.components.LocalReducedMotion
import eus.busdonostia.app.ui.components.clockOf
import eus.busdonostia.app.ui.home.HomeContent
import eus.busdonostia.app.ui.home.HomeUiState
import eus.busdonostia.app.ui.stopdetail.StopDetailContent
import eus.busdonostia.app.ui.stopdetail.StopDetailViewModel
import eus.busdonostia.app.ui.stops.LocationState
import eus.busdonostia.app.ui.stops.StopRow
import eus.busdonostia.app.ui.stops.StopsContentView
import eus.busdonostia.app.ui.stops.StopsUiState
import eus.busdonostia.app.ui.system.BlockedChannelNotice
import eus.busdonostia.app.ui.theme.BusDonostiaTheme
import eus.busdonostia.app.ui.theme.apcaLc
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ErrorCollector
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.ParameterizedRobolectricTestRunner.Parameters
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.Locale
import kotlin.math.abs

@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h640dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DesignAwardMatrixTest(
    private val dark: Boolean,
    private val language: String,
    private val fontScale: Float,
    private val navigationInset: Int,
) {
    @get:Rule
    val compose = createComposeRule()

    @get:Rule
    val failures = ErrorCollector()

    private enum class Screen { HOME, EDITOR, STOPS, DETAIL }

    @Test
    fun contrasteGeometriaYTextoEnLasPantallasReales() {
        val app = ApplicationProvider.getApplicationContext<BusDonostiaApp>()
        val container = app.container
        val catalog = runBlocking { withTimeout(10_000) { container.catalog.filterNotNull().first().getOrThrow() } }
        val catalogStop = catalog.stops.first { it.desc.contains("Mirakontxa", ignoreCase = true) }
        val vm = StopDetailViewModel(container, catalogStop.cod, highlightLine = null)
        // Estado anterior a la primera suscripción a StateFlow o a una petición de llegadas.
        val firstFrame = vm.state.value
        assertEquals(catalogStop.desc, firstFrame.name)
        assertEquals(ArrivalsView.Loading, firstFrame.view)

        val context = localizedContext(app)
        val screen = mutableStateOf(Screen.HOME)
        val stopState = mutableStateOf(firstFrame)
        lateinit var renderedView: View
        var background = Color.Unspecified
        val fetchedAt = 1_700_000_000_000L
        val arrival = Arrival("28", "32", "Ospitaleak", 8, "10:15", ArrivalSource.LIVE, fetchedAt, null)
        compose.setContent {
            CompositionLocalProvider(
                LocalContext provides context,
                LocalResources provides context.resources,
                LocalConfiguration provides context.resources.configuration,
                LocalDensity provides Density(context),
            ) {
                BusDonostiaTheme(darkTheme = dark) {
                    CompositionLocalProvider(
                        LocalBottomDockInset provides navigationInset.dp,
                        LocalReducedMotion provides true,
                    ) {
                        val colors = MaterialTheme.colorScheme
                        val view = LocalView.current
                        SideEffect {
                            renderedView = view
                            background = colors.background
                        }
                        Surface(
                            modifier = Modifier.requiredSize(360.dp, 640.dp).testTag("qa-viewport"),
                            color = colors.background,
                            contentColor = colors.onBackground,
                        ) {
                            when (screen.value) {
                                Screen.HOME -> HomeContent(
                                    state = HomeUiState(catalogReady = true, alertsLoaded = true),
                                    onNavigate = {},
                                    onOpenStop = { _, _, _ -> },
                                    onOpenLine = {},
                                    onOpenSettings = {},
                                    onQueryChange = {},
                                    expandedKey = null,
                                    onToggleFavorite = {},
                                    onRefresh = {},
                                    onQuickAlert = {},
                                )
                                Screen.EDITOR -> AlertEditContentView(
                                    state = AlertEditUiState(
                                        loading = false,
                                        draft = AlertDraft(stopId = catalogStop.cod, lineId = "28", minutesAhead = 15),
                                        stopName = catalogStop.desc,
                                        stopLines = listOf("28"),
                                    ),
                                    modeChannelNotice = BlockedChannelNotice.NONE,
                                    onDone = {},
                                    onOpenChannelSettings = {},
                                    onOpenStopPicker = {},
                                    onCloseStopPicker = {},
                                    onStopQuery = {},
                                    onSelectStop = {},
                                    onSelectLine = {},
                                    onSelectDestination = {},
                                    onSetMinutes = {},
                                    onSetMode = {},
                                    onSave = {},
                                    onConfirmConflict = {},
                                    onDismissConflict = {},
                                )
                                Screen.STOPS -> StopsContentView(
                                    state = StopsUiState(
                                        catalogReady = true,
                                        location = LocationState.Located(43.32, -1.98),
                                        rows = listOf(StopRow(catalogStop.cod, catalogStop.desc, listOf("28"), starred = false)),
                                    ),
                                    onQueryChange = {},
                                    onTabChange = {},
                                    onRefreshLocation = {},
                                    onOpenStop = { _, _, _ -> },
                                    onToggleStar = {},
                                    onAskLocation = {},
                                    onRetryLocation = {},
                                )
                                Screen.DETAIL -> StopDetailContent(
                                    state = stopState.value,
                                    highlightLine = null,
                                    sharedOrigin = null,
                                    hasDirections = false,
                                    onBack = {},
                                    onOpenDirections = {},
                                    onToggleStopStar = {},
                                    onSelectLine = {},
                                    onRefresh = {},
                                    onCreateAlert = { _, _, _ -> },
                                )
                            }
                        }
                    }
                }
            }
        }

        val viewport = compose.onNodeWithTag("qa-viewport").fetchSemanticsNode()
        assertEquals(360, viewport.size.width)
        assertEquals(640, viewport.size.height)
        assertIconContrast(context.getString(R.string.settings_open), background, renderedView)
        checkUi(::assertTouchTargets)

        compose.runOnIdle { screen.value = Screen.EDITOR }
        assertIconContrast(context.getString(R.string.back), background, renderedView)
        val save = compose.onNode(hasClickAction() and hasText(context.getString(R.string.alert_save)))
            .assertIsDisplayed().fetchSemanticsNode()
        assertTrue("Guardar queda encima del inset inferior", save.boundsInRoot.bottom <= 640f - navigationInset)
        val presets = listOf(2, 5, 8, 10, 15).map { context.getString(R.string.alert_minutes_chip, it) }
        val presetRowTop = presets.map { label ->
            val chip = compose.onNode(hasClickAction() and hasText(label))
            chip.performScrollTo().assertIsDisplayed()
            chip.fetchSemanticsNode().boundsInRoot.top
        }
        assertEquals("Cinco presets en la misma fila", 1, presetRowTop.distinct().size)
        presets.forEach { checkUi { assertTextFits(it) } }
        checkUi(::assertTouchTargets)
        checkUi { assertTextFits(context.getString(R.string.alert_step_minutes).uppercase()) }
        compose.onNodeWithContentDescription(context.getString(R.string.alert_minutes_slider))
            .performScrollTo().assertIsDisplayed()
        checkUi { assertTextFits(context.getString(R.string.alert_mode_notification)) }
        checkUi { assertCounterFits(context.getString(R.string.alert_minutes_readout, 15), "15") }
        checkUi(::assertTouchTargets)

        compose.runOnIdle { screen.value = Screen.STOPS }
        checkUi { assertTextFits(context.getString(R.string.stops_by_distance)) }
        checkUi(::assertTouchTargets)

        compose.runOnIdle { screen.value = Screen.DETAIL }
        compose.onNodeWithText(catalogStop.desc).assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.stop_unnamed)).assertDoesNotExist()
        assertIconContrast(context.getString(R.string.back), background, renderedView)

        // Resultado de un error de refresco con caché, manteniendo las mismas llegadas.
        val live = firstFrame.copy(
            view = ArrivalsView.Live(listOf(arrival), null, fetchedAt),
            rows = listOf(ArrivalRow("first", arrival, 8)),
        )
        compose.runOnIdle { stopState.value = live }
        val firstArrival = compose.onNodeWithTag("first-arrival-row").assertIsDisplayed()
        val firstTopPx = firstArrival.fetchSemanticsNode().boundsInRoot.top
        checkUi { assertCounterFits(context.getString(R.string.minutes_short, 8), "8") }
        checkUi(::assertTouchTargets)
        compose.runOnIdle {
            stopState.value = live.copy(
                view = ArrivalsView.Degraded(DegradedReason.STALE, listOf(arrival), null, fetchedAt),
            )
        }
        compose.onNodeWithText(context.getString(R.string.stop_diagnostic_stale, clockOf(fetchedAt))).assertIsDisplayed()
        assertEquals(
            "El error de refresco desplaza la primera fila",
            0f, firstArrival.fetchSemanticsNode().boundsInRoot.top - firstTopPx, 0f,
        )
        checkUi(::assertTouchTargets)
    }

    private fun localizedContext(app: Context): Context = app.createConfigurationContext(
        Configuration(app.resources.configuration).apply {
            setLocales(LocaleList(Locale.forLanguageTag(language)))
            fontScale = this@DesignAwardMatrixTest.fontScale
        },
    )

    private fun assertIconContrast(description: String, background: Color, view: View) {
        val icon = compose.onNodeWithContentDescription(description, useUnmergedTree = true)
            .assertIsDisplayed().fetchSemanticsNode()
        val bounds = icon.boundsInRoot
        val pixels = compose.runOnIdle {
            val width = icon.size.width
            val height = icon.size.height
            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            canvas.translate(-bounds.left, -bounds.top)
            // Robolectric no entrega la respuesta de PixelCopy; dibuja la View Compose con Skia NATIVE.
            view.draw(canvas)
            IntArray(width * height).also {
                bitmap.getPixels(it, 0, width, 0, 0, width, height)
                bitmap.recycle()
            }
        }
        val surrounding = Color(pixels.first())
        val qualifyingPixels = pixels.count {
            val pixel = Color(it)
            pixel != surrounding && abs(apcaLc(pixel, background)) >= 60.0 &&
                abs(apcaLc(pixel, surrounding)) >= 60.0
        }
        assertTrue("$description tiene $qualifyingPixels píxeles de icono con |Lc| ≥ 60", qualifyingPixels >= 12)
    }

    private fun assertTouchTargets() {
        val actions = hasClickAction() or SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress) or
            SemanticsMatcher.keyIsDefined(SemanticsProperties.ToggleableState)
        val nodes = compose.onAllNodes(actions, useUnmergedTree = true).fetchSemanticsNodes()
        for (node in nodes.filter { !it.boundsInRoot.isEmpty }) {
            val touch = if (
                node.touchBoundsInRoot.height < 48f &&
                node.boundsInRoot.height < node.size.height &&
                generateSequence(node.parent) { it.parent }.any {
                    it.config.contains(SemanticsProperties.VerticalScrollAxisRange)
                }
            ) {
                // La opción parcialmente visible debe ofrecer todo el hitbox al desplazarla.
                compose.onNode(SemanticsMatcher("node ${node.id}") { it.id == node.id }, useUnmergedTree = true)
                    .performScrollTo().fetchSemanticsNode().touchBoundsInRoot
            } else {
                node.touchBoundsInRoot
            }
            assertTrue(
                "Objetivo menor que 48×48 dp: ${node.config}, ${touch.width}×${touch.height}",
                touch.width >= 48f && touch.height >= 48f,
            )
        }
    }

    private fun checkUi(assertion: () -> Unit) {
        try {
            assertion()
        } catch (error: AssertionError) {
            failures.addError(error)
        }
    }

    private fun assertTextFits(label: String) {
        val text = compose.onNodeWithText(label, useUnmergedTree = true)
        if (text.fetchSemanticsNode().boundsInRoot.isEmpty) text.performScrollTo()
        text.assertIsDisplayed()
        val layouts = mutableListOf<TextLayoutResult>()
        text.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        assertTrue("$label sin TextLayoutResult", layouts.isNotEmpty())
        layouts.forEach { layout ->
            val input = layout.layoutInput
            assertFalse("$label desborda en vertical", layout.didOverflowHeight)
            val lastLine = layout.lineCount - 1
            assertEquals("$label se corta", input.text.length, layout.getLineEnd(lastLine))
            for (line in 0..lastLine) {
                assertFalse("$label termina en puntos suspensivos", layout.isLineEllipsized(line))
                assertTrue(
                    "$label sale del ancho dibujado",
                    layout.getLineRight(line) - layout.getLineLeft(line) <= layout.size.width,
                )
            }
            // La semántica de Text simple reconstruye el párrafo con el máximo de
            // su padre. Mide el mismo texto con el tamaño efectivamente asignado.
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
            assertFalse("$label desborda ${layout.size}", measured.hasVisualOverflow)
        }
    }

    private fun assertCounterFits(formatted: String, digits: String) {
        val counter = compose.onNodeWithText(formatted, useUnmergedTree = true)
        if (counter.fetchSemanticsNode().boundsInRoot.isEmpty) counter.performScrollTo()
        counter.assertIsDisplayed()
        val pieces = formatted.split(digits, limit = 2)
        val labels = listOf(pieces.first(), digits, pieces.last()).filter(String::isNotEmpty)
        val bounds = counter.getUnclippedBoundsInRoot()
        for (label in labels) {
            assertTextFits(label)
            val part = compose.onNodeWithText(label, useUnmergedTree = true).getUnclippedBoundsInRoot()
            assertTrue("$label sale de los límites del contador", part.left >= bounds.left && part.right <= bounds.right)
        }
    }

    companion object {
        @JvmStatic
        @Parameters(name = "dark={0} locale={1} fontScale={2} navInsetDp={3}")
        fun configurations(): List<Array<Any>> = buildList {
            for (dark in listOf(false, true)) {
                for (language in listOf("es", "eu", "en")) {
                    for (fontScale in listOf(1f, 1.3f)) {
                        for (navigationInset in listOf(24, 48)) {
                            add(arrayOf(dark, language, fontScale, navigationInset))
                        }
                    }
                }
            }
        }
    }
}
