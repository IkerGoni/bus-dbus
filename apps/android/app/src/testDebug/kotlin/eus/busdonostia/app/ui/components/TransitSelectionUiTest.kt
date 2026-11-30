package eus.busdonostia.app.ui.components

import android.content.Context
import android.content.res.Configuration
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.NightsStay
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.semantics.Role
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
import androidx.compose.ui.unit.Density
import androidx.test.core.app.ApplicationProvider
import eus.busdonostia.app.ui.theme.BusDonostiaTheme
import org.junit.Assert.assertEquals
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

    @Test
    fun `chip seleccionable expone semantica de seleccion y respeta estado deshabilitado`() {
        var selected by mutableStateOf(false)
        var disabledClicks = 0
        compose.setContent {
            BusDonostiaTheme {
                CompositionLocalProvider(LocalReducedMotion provides true) {
                    Row {
                        TransitSelectableChip(
                            selected = selected,
                            onClick = { selected = !selected },
                            label = { Text("5 min") },
                        )
                        TransitSelectableChip(
                            selected = false,
                            enabled = false,
                            onClick = { disabledClicks++ },
                            label = { Text("15 min") },
                        )
                    }
                }
            }
        }

        val active = compose.onNodeWithText("5 min")
        active.assertIsNotSelected()
        assertEquals(Role.RadioButton, active.fetchSemanticsNode().config.getOrNull(SemanticsProperties.Role))

        active.performClick()
        compose.waitForIdle()
        active.assertIsSelected()

        compose.onNodeWithText("15 min").performClick()
        compose.waitForIdle()
        assertEquals(0, disabledClicks)
    }

    @Test
    fun `segmented sin iconos conserva firma semantica y comportamiento`() {
        var selectedIndex by mutableIntStateOf(0)
        val labels = listOf("Cercanas", "Favoritas", "Recientes")
        compose.setContent {
            BusDonostiaTheme {
                CompositionLocalProvider(LocalReducedMotion provides true) {
                    TransitSegmentedControl(
                        labels = labels,
                        selectedIndex = selectedIndex,
                        onSelected = { selectedIndex = it },
                    )
                }
            }
        }

        compose.onNodeWithText("Cercanas").assertIsSelected()
        compose.onNodeWithText("Favoritas").assertIsNotSelected()
        compose.onNodeWithText("Recientes").assertIsNotSelected()
        labels.indices.forEach { i ->
            compose.onAllNodesWithTag("$SEGMENTED_LEADING_ICON_TAG_PREFIX$i", useUnmergedTree = true).assertCountEquals(0)
        }

        compose.onNodeWithText("Favoritas").performClick()
        compose.waitForIdle()
        assertEquals(1, selectedIndex)
        compose.onNodeWithText("Cercanas").assertIsNotSelected()
        compose.onNodeWithText("Favoritas").assertIsSelected()
    }

    @Test
    fun `segmented con iconos opcionales los coloca a la izquierda como decorativos a escala 1_3`() {
        val base = ApplicationProvider.getApplicationContext<Context>()
        val scaledContext = base.createConfigurationContext(
            Configuration(base.resources.configuration).apply { fontScale = 1.3f },
        )
        var selectedIndex by mutableIntStateOf(0)
        val labels = listOf("Todas", "Favoritas", "Nocturnas")
        compose.setContent {
            CompositionLocalProvider(
                LocalContext provides scaledContext,
                LocalResources provides scaledContext.resources,
                LocalConfiguration provides scaledContext.resources.configuration,
                LocalDensity provides Density(scaledContext),
            ) {
                BusDonostiaTheme {
                    CompositionLocalProvider(LocalReducedMotion provides true) {
                        Column {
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

        compose.onAllNodesWithTag("${SEGMENTED_LEADING_ICON_TAG_PREFIX}0", useUnmergedTree = true).assertCountEquals(0)
        for ((index, label) in listOf(1 to "Favoritas", 2 to "Nocturnas")) {
            val icon = compose.onNodeWithTag("$SEGMENTED_LEADING_ICON_TAG_PREFIX$index", useUnmergedTree = true).fetchSemanticsNode()
            val text = compose.onNodeWithText(label, useUnmergedTree = true).fetchSemanticsNode()
            assertNull("Icono de segmento $label debe ser decorativo", icon.config.getOrNull(SemanticsProperties.ContentDescription))
            assertTrue(
                "Icono de $label (${icon.boundsInRoot}) debe ir a la izquierda del texto (${text.boundsInRoot})",
                icon.boundsInRoot.right <= text.boundsInRoot.left,
            )
        }

        compose.onNodeWithText("Nocturnas").performClick()
        compose.waitForIdle()
        assertEquals(2, selectedIndex)
        compose.onNodeWithText("Nocturnas").assertIsSelected()
        compose.onNodeWithText("Todas").assertIsNotSelected()
    }

    @Test(expected = IllegalArgumentException::class)
    fun `segmented rechaza lista de iconos con cardinalidad distinta a etiquetas`() {
        compose.setContent {
            BusDonostiaTheme {
                TransitSegmentedControl(
                    labels = listOf("Todas", "Favoritas", "Nocturnas"),
                    selectedIndex = 0,
                    onSelected = {},
                    leadingIcons = listOf(Icons.Filled.Star),
                )
            }
        }
        compose.waitForIdle()
    }
}
