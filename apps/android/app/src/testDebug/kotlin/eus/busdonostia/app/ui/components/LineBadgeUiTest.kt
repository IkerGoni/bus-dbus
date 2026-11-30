package eus.busdonostia.app.ui.components

import android.content.Context
import android.content.res.Configuration
import android.os.LocaleList
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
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
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.test.core.app.ApplicationProvider
import eus.busdonostia.app.R
import eus.busdonostia.app.TestData
import eus.busdonostia.app.ui.lines.LineRow
import eus.busdonostia.app.ui.lines.LinesContentView
import eus.busdonostia.app.ui.lines.LinesFilter
import eus.busdonostia.app.ui.lines.LinesUiState
import eus.busdonostia.app.ui.theme.BusDonostiaTheme
import eus.busdonostia.app.ui.theme.DesignTokens
import eus.busdonostia.app.ui.theme.LineColorRegistry
import eus.busdonostia.app.ui.theme.LocalLineColorRegistry
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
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
class LineBadgeUiTest {
    @get:Rule
    val compose = createComposeRule()

    private val registry by lazy { LineColorRegistry.from(TestData.catalog) }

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
    fun `badge nocturno compacto omite luna y anuncia linea nocturna sin duplicar codigo`() {
        val context = localizedContext("es")
        val measured = mutableMapOf<String, LineBadgeMeasuredLayout>()
        compose.setContent {
            CompositionLocalProvider(
                LocalContext provides context,
                LocalResources provides context.resources,
                LocalConfiguration provides context.resources.configuration,
                LocalDensity provides Density(context),
                LocalLineColorRegistry provides registry,
                LocalLineBadgeLayoutProbe provides { id, layout -> measured[id] = layout },
            ) {
                BusDonostiaTheme {
                    LineBadge("B4")
                }
            }
        }

        val expectedA11y = context.getString(R.string.a11y_line_night, "B4")
        assertEquals("Línea nocturna B4", expectedA11y)
        val badgeNode = compose.onNodeWithContentDescription(expectedA11y).fetchSemanticsNode()
        assertTrue("El badge aislado debe exponer un único nodo hoja", badgeNode.children.isEmpty())
        assertNull("El nodo del badge no debe duplicar el código en SemanticsProperties.Text", badgeNode.config.getOrNull(SemanticsProperties.Text))
        compose.onAllNodesWithText("B4").assertCountEquals(0)
        assertTrue(badgeNode.size.width >= DesignTokens.lineBadgeSize.value)
        assertTrue(badgeNode.size.height >= DesignTokens.lineBadgeSize.value)

        val layout = checkNotNull(measured["B4"])
        assertNull("El badge nocturno compacto no debe dibujar luna", layout.moonBounds)
        assertNotNull(layout.codeBounds)
        assertEquals(1, checkNotNull(layout.codeTextLayout).lineCount)
    }

    @Test
    fun `badge compacto de tres caracteres crece sin recorte a escala 1_3`() {
        val context = localizedContext("es", fontScale = 1.3f)
        val measured = mutableMapOf<String, LineBadgeMeasuredLayout>()
        compose.setContent {
            CompositionLocalProvider(
                LocalContext provides context,
                LocalResources provides context.resources,
                LocalConfiguration provides context.resources.configuration,
                LocalDensity provides Density(context),
                LocalLineColorRegistry provides registry,
                LocalLineBadgeLayoutProbe provides { id, layout -> measured[id] = layout },
            ) {
                BusDonostiaTheme {
                    Row {
                        LineBadge("B10", size = DesignTokens.lineBadgeChipSize)
                    }
                }
            }
        }

        val expectedA11y = context.getString(R.string.a11y_line_night, "B10")
        val badge = compose.onNodeWithContentDescription(expectedA11y).fetchSemanticsNode()
        val layout = checkNotNull(measured["B10"])
        assertNull(layout.moonBounds)
        val badgeBounds = checkNotNull(layout.badgeBounds)
        val codeBounds = checkNotNull(layout.codeBounds)
        val textLayout = checkNotNull(layout.codeTextLayout)
        assertEquals(1, textLayout.lineCount)
        assertFalse(textLayout.didOverflowWidth)
        assertFalse(textLayout.didOverflowHeight)
        assertTrue(codeBounds.width > 0f)
        assertTrue(codeBounds.left >= badgeBounds.left && codeBounds.right <= badgeBounds.right)
        assertTrue(codeBounds.top >= badgeBounds.top && codeBounds.bottom <= badgeBounds.bottom)
        assertTrue(badge.boundsInRoot.width >= DesignTokens.lineBadgeChipSize.value)
        assertTrue(badge.boundsInRoot.height >= DesignTokens.lineBadgeChipSize.value)
    }

    @Test
    fun `badge nocturno grande coloca luna decorativa a la izquierda sin solape a escala 1_3`() {
        val lineState = mutableStateOf("B4")
        val scaleState = mutableFloatStateOf(1.0f)
        val measured = mutableMapOf<String, LineBadgeMeasuredLayout>()

        compose.setContent {
            val context = localizedContext("es", fontScale = scaleState.floatValue)
            CompositionLocalProvider(
                LocalContext provides context,
                LocalResources provides context.resources,
                LocalConfiguration provides context.resources.configuration,
                LocalDensity provides Density(context),
                LocalLineColorRegistry provides registry,
                LocalLineBadgeLayoutProbe provides { id, layout -> measured[id] = layout },
            ) {
                BusDonostiaTheme {
                    Row {
                        LineBadge(lineState.value, size = DesignTokens.lineBadgeLarge)
                    }
                }
            }
        }

        for (lineId in listOf("B4", "B10")) {
            val measuredWidths = mutableMapOf<Float, Float>()
            for (scale in listOf(1.0f, 1.3f)) {
                compose.runOnIdle {
                    lineState.value = lineId
                    scaleState.floatValue = scale
                }
                compose.waitForIdle()

                val expectedA11y = localizedContext("es", scale).getString(R.string.a11y_line_night, lineId)
                val badge = compose.onNodeWithContentDescription(expectedA11y).fetchSemanticsNode()
                assertTrue("$lineId@$scale: el badge grande debe ser un único nodo accesible", badge.children.isEmpty())
                assertNull("$lineId@$scale: código no debe duplicar lectura", badge.config.getOrNull(SemanticsProperties.Text))
                compose.onAllNodesWithText(lineId).assertCountEquals(0)

                val layout = checkNotNull(measured[lineId])
                val badgeBounds = checkNotNull(layout.badgeBounds)
                val moonBounds = checkNotNull(layout.moonBounds) { "$lineId@$scale: debe renderizar luna en grande" }
                val codeBounds = checkNotNull(layout.codeBounds)
                val textLayout = checkNotNull(layout.codeTextLayout)

                assertEquals("$lineId@$scale: una sola línea", 1, textLayout.lineCount)
                assertFalse("$lineId@$scale: sin desbordamiento horizontal", textLayout.didOverflowWidth)
                assertFalse("$lineId@$scale: sin desbordamiento vertical", textLayout.didOverflowHeight)
                assertTrue("$lineId@$scale: el código debe medir ancho positivo (${codeBounds.width})", codeBounds.width > 0f)
                assertTrue(
                    "$lineId@$scale: luna ($moonBounds) debe quedar a la izquierda del código ($codeBounds) sin solape",
                    moonBounds.right <= codeBounds.left,
                )
                assertTrue(
                    "$lineId@$scale: luna ($moonBounds) fuera del badge ($badgeBounds)",
                    moonBounds.left >= badgeBounds.left && moonBounds.top >= badgeBounds.top && moonBounds.bottom <= badgeBounds.bottom,
                )
                assertTrue(
                    "$lineId@$scale: código ($codeBounds) fuera del badge ($badgeBounds)",
                    codeBounds.right <= badgeBounds.right && codeBounds.top >= badgeBounds.top && codeBounds.bottom <= badgeBounds.bottom,
                )
                assertTrue(
                    "$lineId@$scale: alto mínimo ${DesignTokens.lineBadgeLarge.value}dp, obtenido ${badgeBounds.height}",
                    badgeBounds.height >= DesignTokens.lineBadgeLarge.value,
                )
                assertTrue(
                    "$lineId@$scale: ancho mínimo ${DesignTokens.lineBadgeLarge.value}dp, obtenido ${badgeBounds.width}",
                    badgeBounds.width >= DesignTokens.lineBadgeLarge.value,
                )
                measuredWidths[scale] = badgeBounds.width
            }
            assertTrue(
                "$lineId: el badge grande debe expandirse a 1.3x (${measuredWidths[1.0f]} -> ${measuredWidths[1.3f]})",
                measuredWidths.getValue(1.3f) > measuredWidths.getValue(1.0f),
            )
        }
    }

    @Test
    fun `badge diurno grande omite luna y a11y nocturna respeta ES EU EN`() {
        val localeState = mutableStateOf("es")
        val measured = mutableMapOf<String, LineBadgeMeasuredLayout>()
        compose.setContent {
            val context = localizedContext(localeState.value)
            CompositionLocalProvider(
                LocalContext provides context,
                LocalResources provides context.resources,
                LocalConfiguration provides context.resources.configuration,
                LocalDensity provides Density(context),
                LocalLineColorRegistry provides registry,
                LocalLineBadgeLayoutProbe provides { id, layout -> measured[id] = layout },
            ) {
                BusDonostiaTheme {
                    Column {
                        LineBadge("28", size = DesignTokens.lineBadgeLarge)
                        LineBadge("B4", size = DesignTokens.lineBadgeLarge)
                    }
                }
            }
        }

        val expectedByLocale = mapOf(
            "es" to ("Línea 28" to "Línea nocturna B4"),
            "eu" to ("28 linea" to "Gaueko B4 linea"),
            "en" to ("Line 28" to "Night line B4"),
        )
        for ((locale, expected) in expectedByLocale) {
            val (dayLabel, nightLabel) = expected
            compose.runOnIdle { localeState.value = locale }
            compose.waitForIdle()

            val dayNode = compose.onNodeWithContentDescription(dayLabel).fetchSemanticsNode()
            assertNull("$locale: diurna no duplica código", dayNode.config.getOrNull(SemanticsProperties.Text))
            assertTrue("$locale: diurna es hoja única", dayNode.children.isEmpty())
            val nightNode = compose.onNodeWithContentDescription(nightLabel).fetchSemanticsNode()
            assertNull("$locale: nocturna no duplica código", nightNode.config.getOrNull(SemanticsProperties.Text))
            assertTrue("$locale: nocturna es hoja única", nightNode.children.isEmpty())

            assertNull("$locale: la diurna grande no debe renderizar luna", checkNotNull(measured["28"]).moonBounds)
            assertNotNull("$locale: la nocturna grande debe renderizar luna", checkNotNull(measured["B4"]).moonBounds)
        }
    }

    @Test
    fun `chip seleccionable con LineBadge fusiona un unico nodo accionable con nombre rol estado y clic en ES EU EN`() {
        val localeState = mutableStateOf("es")
        val selectedState = mutableStateOf(false)
        val lineState = mutableStateOf("B4")

        compose.setContent {
            val context = localizedContext(localeState.value)
            CompositionLocalProvider(
                LocalContext provides context,
                LocalResources provides context.resources,
                LocalConfiguration provides context.resources.configuration,
                LocalDensity provides Density(context),
                LocalLineColorRegistry provides registry,
            ) {
                BusDonostiaTheme {
                    CompositionLocalProvider(LocalReducedMotion provides true) {
                        TransitSelectableChip(
                            selected = selectedState.value,
                            lineFilter = true,
                            onClick = { selectedState.value = !selectedState.value },
                            label = {
                                LineBadge(
                                    lineId = lineState.value,
                                    size = DesignTokens.lineBadgeChipSize,
                                )
                            },
                        )
                    }
                }
            }
        }

        val cases = listOf(
            Triple("es", "B4", R.string.a11y_line_night),
            Triple("eu", "B4", R.string.a11y_line_night),
            Triple("en", "B4", R.string.a11y_line_night),
            Triple("es", "28", R.string.a11y_line),
            Triple("eu", "28", R.string.a11y_line),
            Triple("en", "28", R.string.a11y_line),
        )
        for ((locale, lineId, resId) in cases) {
            compose.runOnIdle {
                localeState.value = locale
                lineState.value = lineId
                selectedState.value = false
            }
            compose.waitForIdle()

            val expectedName = localizedContext(locale).getString(resId, lineId)

            // Estado no seleccionado: un único nodo accionable con nombre, rol, onClick y sin hijos separados.
            val clickableNodes = compose.onAllNodes(hasClickAction(), useUnmergedTree = false).fetchSemanticsNodes()
            assertEquals("$locale/$lineId: debe existir un único nodo clicable", 1, clickableNodes.size)

            val chip = compose.onNodeWithContentDescription(expectedName, useUnmergedTree = false)
            chip.assertIsNotSelected()
            val unselectedNode = chip.fetchSemanticsNode()
            assertEquals("$locale/$lineId: el nodo nombrado debe ser el propio chip clicable", clickableNodes.single().id, unselectedNode.id)
            assertEquals(Role.RadioButton, unselectedNode.config.getOrNull(SemanticsProperties.Role))
            assertNotNull(unselectedNode.config.getOrNull(SemanticsActions.OnClick))
            assertEquals(listOf(expectedName), unselectedNode.config.getOrNull(SemanticsProperties.ContentDescription))
            assertNull("$locale/$lineId: no debe duplicar lectura del código", unselectedNode.config.getOrNull(SemanticsProperties.Text))
            assertTrue("$locale/$lineId: no debe dividir el badge en un nodo hijo separado", unselectedNode.children.isEmpty())

            // Clic -> estado seleccionado: conserva el mismo nodo único accionable y actualiza estado.
            chip.performClick()
            compose.waitForIdle()

            assertTrue("$locale/$lineId: el clic debe alternar selección", selectedState.value)
            chip.assertIsSelected()
            val selectedNode = chip.fetchSemanticsNode()
            assertEquals(Role.RadioButton, selectedNode.config.getOrNull(SemanticsProperties.Role))
            assertNotNull(selectedNode.config.getOrNull(SemanticsActions.OnClick))
            assertEquals(listOf(expectedName), selectedNode.config.getOrNull(SemanticsProperties.ContentDescription))
            assertNull(selectedNode.config.getOrNull(SemanticsProperties.Text))
            assertTrue(selectedNode.children.isEmpty())
            compose.onAllNodesWithText(lineId).assertCountEquals(0)
        }
    }

    @Test
    fun `tarjeta real de Lineas para B4 anuncia linea nocturna una sola vez y conserva navegacion y favorito`() {
        val context = localizedContext("es")
        val b4 = TestData.catalog.lines.first { it.cod == "B4" }
        val opened = mutableListOf<String>()
        val starred = mutableStateOf(false)

        compose.setContent {
            CompositionLocalProvider(
                LocalContext provides context,
                LocalResources provides context.resources,
                LocalConfiguration provides context.resources.configuration,
                LocalDensity provides Density(context),
                LocalLineColorRegistry provides registry,
            ) {
                BusDonostiaTheme {
                    CompositionLocalProvider(LocalReducedMotion provides true) {
                        LinesContentView(
                            state = LinesUiState(
                                catalogReady = true,
                                filter = LinesFilter.NIGHT,
                                total = 1,
                                rows = listOf(
                                    LineRow(
                                        lineId = b4.cod,
                                        destinations = b4.destinations,
                                        night = true,
                                        starred = starred.value,
                                    ),
                                ),
                            ),
                            onQueryChange = {},
                            onFilterChange = {},
                            onOpenLine = { opened += it },
                            onToggleStar = { starred.value = !starred.value },
                        )
                    }
                }
            }
        }

        val expectedA11y = context.getString(R.string.a11y_line_night, "B4")
        val card = compose.onNodeWithContentDescription(expectedA11y, useUnmergedTree = false)
        val cardNode = card.fetchSemanticsNode()
        assertEquals(
            "La tarjeta nocturna no debe duplicar la descripción con el icono decorativo",
            listOf(expectedA11y),
            cardNode.config.getOrNull(SemanticsProperties.ContentDescription),
        )
        val cardTexts = cardNode.config.getOrNull(SemanticsProperties.Text)?.map { it.text }.orEmpty()
        assertTrue(
            "La tarjeta debe conservar el destino principal (${b4.destinations.first()}), obtenido $cardTexts",
            cardTexts.contains(b4.destinations.first()),
        )

        card.performClick()
        compose.waitForIdle()
        assertEquals(listOf("B4"), opened)

        val starDescription = context.getString(R.string.a11y_favorite_line, "B4")
        val star = compose.onNodeWithContentDescription(starDescription, useUnmergedTree = false)
        assertEquals(
            androidx.compose.ui.state.ToggleableState.Off,
            star.fetchSemanticsNode().config.getOrNull(SemanticsProperties.ToggleableState),
        )
        star.performClick()
        compose.waitForIdle()
        assertTrue(starred.value)
        assertEquals(
            androidx.compose.ui.state.ToggleableState.On,
            star.fetchSemanticsNode().config.getOrNull(SemanticsProperties.ToggleableState),
        )
    }
}
