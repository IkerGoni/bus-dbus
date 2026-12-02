package eus.busdonostia.app.ui.components

import android.content.Context
import android.content.res.Configuration
import android.os.LocaleList
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.NightsStay
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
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
import eus.busdonostia.app.ui.theme.BusDonostiaTheme
import eus.busdonostia.app.ui.theme.DesignTokens
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h640dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TransitSelectionUiTest {
    @get:Rule
    val compose = createComposeRule()

    private fun localizedContext(language: String, fontScale: Float = 1f): Context {
        val base = ApplicationProvider.getApplicationContext<Context>()
        return base.createConfigurationContext(
            Configuration(base.resources.configuration).apply {
                setLocales(LocaleList(Locale.forLanguageTag(language)))
                this.fontScale = fontScale
            },
        )
    }

    @Test
    fun `chip seleccionable expone semantica de seleccion y respeta estado deshabilitado`() {
        var selected by mutableStateOf(false)
        var disabledClicks = 0
        val context = localizedContext("es")
        val fiveMin = context.getString(R.string.alert_minutes_chip, 5)
        val fifteenMin = context.getString(R.string.alert_minutes_chip, 15)
        compose.setContent {
            BusDonostiaTheme {
                CompositionLocalProvider(LocalReducedMotion provides true) {
                    Row {
                        TransitSelectableChip(
                            selected = selected,
                            onClick = { selected = !selected },
                            label = { Text(fiveMin) },
                        )
                        TransitSelectableChip(
                            selected = false,
                            enabled = false,
                            onClick = { disabledClicks++ },
                            label = { Text(fifteenMin) },
                        )
                    }
                }
            }
        }

        val active = compose.onNodeWithText(fiveMin)
        active.assertIsNotSelected()
        assertEquals(Role.RadioButton, active.fetchSemanticsNode().config.getOrNull(SemanticsProperties.Role))

        active.performClick()
        compose.waitForIdle()
        active.assertIsSelected()

        compose.onNodeWithText(fifteenMin).performClick()
        compose.waitForIdle()
        assertEquals(0, disabledClicks)
    }

    @Test
    fun `segmented sin iconos conserva firma semantica anchos equitativos y comportamiento`() {
        val context = localizedContext("es")
        var selectedIndex by mutableIntStateOf(0)
        val labels = listOf(
            context.getString(R.string.stops_tab_nearby),
            context.getString(R.string.stops_tab_favorites),
            context.getString(R.string.stops_tab_recents),
        )
        compose.setContent {
            CompositionLocalProvider(
                LocalContext provides context,
                LocalResources provides context.resources,
                LocalConfiguration provides context.resources.configuration,
                LocalDensity provides Density(context),
            ) {
                BusDonostiaTheme {
                    CompositionLocalProvider(LocalReducedMotion provides true) {
                        Box(Modifier.width(288.dp)) {
                            TransitSegmentedControl(
                                labels = labels,
                                selectedIndex = selectedIndex,
                                onSelected = { selectedIndex = it },
                            )
                        }
                    }
                }
            }
        }

        compose.onNodeWithText(labels[0]).assertIsSelected()
        compose.onNodeWithText(labels[1]).assertIsNotSelected()
        compose.onNodeWithText(labels[2]).assertIsNotSelected()
        labels.indices.forEach { i ->
            compose.onAllNodesWithTag("$SEGMENTED_LEADING_ICON_TAG_PREFIX$i", useUnmergedTree = true).assertCountEquals(0)
        }
        val widths = labels.map { compose.onNodeWithText(it).fetchSemanticsNode().size.width }
        assertEquals("Sin iconos y con holgura, los 3 segmentos conservan reparto equitativo", listOf(96, 96, 96), widths)

        compose.onNodeWithText(labels[1]).performClick()
        compose.waitForIdle()
        assertEquals(1, selectedIndex)
        compose.onNodeWithText(labels[0]).assertIsNotSelected()
        compose.onNodeWithText(labels[1]).assertIsSelected()
    }

    @Test
    fun `segmented compacto 288dp con iconos a escala 1_3 mantiene una sola linea completa en ES EU EN y todos los estados`() {
        val localeState = mutableStateOf("es")
        val widthDpState = mutableIntStateOf(288)
        var selectedIndex by mutableIntStateOf(0)

        compose.setContent {
            val context = localizedContext(localeState.value, fontScale = 1.3f)
            val labels = listOf(
                context.getString(R.string.filter_all),
                context.getString(R.string.stops_tab_favorites),
                context.getString(R.string.lines_filter_night),
            )
            CompositionLocalProvider(
                LocalContext provides context,
                LocalResources provides context.resources,
                LocalConfiguration provides context.resources.configuration,
                LocalDensity provides Density(context),
            ) {
                BusDonostiaTheme {
                    CompositionLocalProvider(LocalReducedMotion provides true) {
                        Box(Modifier.width(widthDpState.intValue.dp)) {
                            TransitSegmentedControl(
                                labels = labels,
                                selectedIndex = selectedIndex,
                                onSelected = { selectedIndex = it },
                                leadingIcons = listOf(null, Icons.Filled.Star, Icons.Outlined.NightsStay),
                            )
                        }
                    }
                }
            }
        }

        for (widthDp in listOf(288, 328)) {
            for (locale in listOf("es", "eu", "en")) {
                val context = localizedContext(locale, fontScale = 1.3f)
                val labels = listOf(
                    context.getString(R.string.filter_all),
                    context.getString(R.string.stops_tab_favorites),
                    context.getString(R.string.lines_filter_night),
                )
                for (activeIndex in labels.indices) {
                    compose.runOnIdle {
                        widthDpState.intValue = widthDp
                        localeState.value = locale
                        selectedIndex = activeIndex
                    }
                    compose.waitForIdle()

                    compose.onAllNodesWithTag("${SEGMENTED_LEADING_ICON_TAG_PREFIX}0", useUnmergedTree = true).assertCountEquals(0)

                    labels.forEachIndexed { index, label ->
                        val tag = "$locale@${widthDp}dp[sel=$activeIndex,seg=$index:$label]"
                        val segment = compose.onNodeWithText(label, useUnmergedTree = false)
                        if (index == activeIndex) segment.assertIsSelected() else segment.assertIsNotSelected()
                        val segmentNode = segment.fetchSemanticsNode()
                        assertTrue("$tag: objetivo táctil >= 48dp (${segmentNode.size})", segmentNode.size.width >= DesignTokens.touchTargetMin.value && segmentNode.size.height >= DesignTokens.touchTargetMin.value)

                        val textInteraction = compose.onNodeWithText(label, useUnmergedTree = true)
                        val layouts = mutableListOf<TextLayoutResult>()
                        textInteraction.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
                        assertTrue("$tag: sin TextLayoutResult", layouts.isNotEmpty())
                        val layout = layouts.first()
                        val input = layout.layoutInput
                        assertEquals("$tag: debe caber en 1 sola línea", 1, layout.lineCount)
                        assertEquals("$tag: etiqueta completa sin recorte", label.length, layout.getLineEnd(0))
                        assertFalse("$tag: sin puntos suspensivos", layout.isLineEllipsized(0))
                        assertFalse("$tag: sin desbordamiento vertical", layout.didOverflowHeight)
                        assertTrue(
                            "$tag: línea dibujada (${layout.getLineRight(0) - layout.getLineLeft(0)}) debe caber en el ancho del texto (${layout.size.width})",
                            layout.getLineRight(0) - layout.getLineLeft(0) <= layout.size.width,
                        )
                        val remeasured = TextMeasurer(input.fontFamilyResolver, input.density, input.layoutDirection)
                            .measure(
                                text = input.text,
                                style = input.style,
                                overflow = input.overflow,
                                softWrap = input.softWrap,
                                maxLines = input.maxLines,
                                placeholders = input.placeholders,
                                constraints = Constraints(maxWidth = layout.size.width, maxHeight = layout.size.height),
                            )
                        assertFalse("$tag: TextMeasurer detecta desbordamiento en ${layout.size}", remeasured.hasVisualOverflow)

                        val textBounds = textInteraction.fetchSemanticsNode().boundsInRoot
                        val segBounds = segmentNode.boundsInRoot
                        assertTrue(
                            "$tag: texto ($textBounds) dentro del segmento ($segBounds)",
                            textBounds.left >= segBounds.left && textBounds.right <= segBounds.right &&
                                textBounds.top >= segBounds.top && textBounds.bottom <= segBounds.bottom,
                        )

                        if (index > 0) {
                            val iconNode = compose.onNodeWithTag("$SEGMENTED_LEADING_ICON_TAG_PREFIX$index", useUnmergedTree = true).fetchSemanticsNode()
                            assertNull("$tag: icono debe ser decorativo", iconNode.config.getOrNull(SemanticsProperties.ContentDescription))
                            val iconBounds = iconNode.boundsInRoot
                            assertTrue(
                                "$tag: icono ($iconBounds) debe quedar a la izquierda del texto ($textBounds)",
                                iconBounds.right <= textBounds.left,
                            )
                            assertTrue(
                                "$tag: icono ($iconBounds) dentro del segmento ($segBounds)",
                                iconBounds.left >= segBounds.left && iconBounds.top >= segBounds.top && iconBounds.bottom <= segBounds.bottom,
                            )
                        }
                    }
                }
            }
        }

        // Verifica interacción clicable real tras recorrer estados.
        val lastLabel = localizedContext("en", 1.3f).getString(R.string.lines_filter_night)
        compose.runOnIdle {
            localeState.value = "en"
            widthDpState.intValue = 288
            selectedIndex = 0
        }
        compose.waitForIdle()
        compose.onNodeWithText(lastLabel).performClick()
        compose.waitForIdle()
        assertEquals(2, selectedIndex)
        compose.onNodeWithText(lastLabel).assertIsSelected()
    }

    @Test
    fun `segmented 288dp con iconos y fontScale 1_5 soporta alturas desiguales en una sola pasada`() {
        val context = localizedContext("es", fontScale = 1.5f)
        var selectedIndex by mutableIntStateOf(2)
        val labels = listOf(
            context.getString(R.string.filter_all),
            context.getString(R.string.stops_tab_favorites),
            context.getString(R.string.lines_filter_night),
        )
        compose.setContent {
            CompositionLocalProvider(
                LocalContext provides context,
                LocalResources provides context.resources,
                LocalConfiguration provides context.resources.configuration,
                LocalDensity provides Density(context),
            ) {
                BusDonostiaTheme {
                    CompositionLocalProvider(LocalReducedMotion provides true) {
                        Box(Modifier.width(288.dp)) {
                            TransitSegmentedControl(
                                labels = labels,
                                selectedIndex = selectedIndex,
                                onSelected = { selectedIndex = it },
                                leadingIcons = listOf(null, Icons.Filled.Star, Icons.Outlined.NightsStay),
                            )
                        }
                    }
                }
            }
        }

        compose.waitForIdle()
        compose.onNodeWithText(labels[2]).assertIsSelected()
        compose.onNodeWithText(labels[0]).assertIsNotSelected()
        compose.onNodeWithText(labels[1]).assertIsNotSelected()
        val heights = labels.map { label ->
            val node = compose.onNodeWithText(label, useUnmergedTree = false).fetchSemanticsNode()
            assertEquals(Role.RadioButton, node.config.getOrNull(SemanticsProperties.Role))
            assertTrue("$label: objetivo táctil >= 48dp (${node.size})", node.size.width >= DesignTokens.touchTargetMin.value && node.size.height >= DesignTokens.touchTargetMin.value)
            node.size.height
        }
        assertEquals("Todos los segmentos comparten altura unificada sin doble medición", 1, heights.distinct().size)

        compose.onNodeWithText(labels[0]).performClick()
        compose.waitForIdle()
        assertEquals(0, selectedIndex)
        compose.onNodeWithText(labels[0]).assertIsSelected()
    }

    @Test
    fun `segmented sin iconos respeta maxHeight menor que 48dp sin lanzar excepcion`() {
        val context = localizedContext("es")
        var selectedIndex by mutableIntStateOf(0)
        val labels = listOf(
            context.getString(R.string.alert_mode_notification),
            context.getString(R.string.alert_mode_alarm),
        )
        compose.setContent {
            CompositionLocalProvider(
                LocalContext provides context,
                LocalResources provides context.resources,
                LocalConfiguration provides context.resources.configuration,
                LocalDensity provides Density(context),
            ) {
                BusDonostiaTheme {
                    CompositionLocalProvider(LocalReducedMotion provides true) {
                        TransitSegmentedControl(
                            labels = labels,
                            selectedIndex = selectedIndex,
                            onSelected = { selectedIndex = it },
                            modifier = Modifier.heightIn(max = 44.dp),
                        )
                    }
                }
            }
        }

        compose.waitForIdle()
        compose.onNodeWithText(labels[0]).assertIsSelected()
        compose.onNodeWithText(labels[1]).assertIsNotSelected()
        labels.forEach { label ->
            val node = compose.onNodeWithText(label).fetchSemanticsNode()
            assertTrue("$label debe respetar tope 44dp, obtenido ${node.size.height}", node.size.height <= 44)
        }
        compose.onNodeWithText(labels[1]).performClick()
        compose.waitForIdle()
        assertEquals(1, selectedIndex)
        compose.onNodeWithText(labels[1]).assertIsSelected()
    }

    @Test(expected = IllegalArgumentException::class)
    fun `segmented rechaza lista de iconos con cardinalidad distinta a etiquetas`() {
        val context = localizedContext("es")
        compose.setContent {
            BusDonostiaTheme {
                TransitSegmentedControl(
                    labels = listOf(
                        context.getString(R.string.filter_all),
                        context.getString(R.string.stops_tab_favorites),
                        context.getString(R.string.lines_filter_night),
                    ),
                    selectedIndex = 0,
                    onSelected = {},
                    leadingIcons = listOf(Icons.Filled.Star),
                )
            }
        }
        compose.waitForIdle()
    }
}
