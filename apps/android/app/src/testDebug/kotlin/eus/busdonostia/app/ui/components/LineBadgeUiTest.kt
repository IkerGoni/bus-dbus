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
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Density
import androidx.test.core.app.ApplicationProvider
import eus.busdonostia.app.R
import eus.busdonostia.app.TestData
import eus.busdonostia.app.ui.theme.BusDonostiaTheme
import eus.busdonostia.app.ui.theme.DesignTokens
import eus.busdonostia.app.ui.theme.LineColorRegistry
import eus.busdonostia.app.ui.theme.LocalLineColorRegistry
import java.util.Locale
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
        compose.setContent {
            CompositionLocalProvider(
                LocalContext provides context,
                LocalResources provides context.resources,
                LocalConfiguration provides context.resources.configuration,
                LocalDensity provides Density(context),
                LocalLineColorRegistry provides registry,
            ) {
                BusDonostiaTheme {
                    LineBadge("B4")
                }
            }
        }

        val expectedA11y = context.getString(R.string.a11y_line_night, "B4")
        assertEquals("Línea nocturna B4", expectedA11y)
        val badgeNode = compose.onNodeWithContentDescription(expectedA11y).fetchSemanticsNode()
        assertNull("El nodo del badge no debe duplicar el código en SemanticsProperties.Text", badgeNode.config.getOrNull(SemanticsProperties.Text))
        compose.onAllNodesWithText("B4").assertCountEquals(0)
        compose.onAllNodesWithTag(LINE_BADGE_NIGHT_ICON_TAG, useUnmergedTree = true).assertCountEquals(0)
        assertTrue(badgeNode.size.width >= DesignTokens.lineBadgeSize.value)
        assertTrue(badgeNode.size.height >= DesignTokens.lineBadgeSize.value)
    }

    @Test
    fun `badge compacto de tres caracteres crece sin recorte a escala 1_3`() {
        val context = localizedContext("es", fontScale = 1.3f)
        compose.setContent {
            CompositionLocalProvider(
                LocalContext provides context,
                LocalResources provides context.resources,
                LocalConfiguration provides context.resources.configuration,
                LocalDensity provides Density(context),
                LocalLineColorRegistry provides registry,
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
        val code = compose.onNodeWithTag(LINE_BADGE_CODE_TAG, useUnmergedTree = true).fetchSemanticsNode()
        compose.onAllNodesWithTag(LINE_BADGE_NIGHT_ICON_TAG, useUnmergedTree = true).assertCountEquals(0)
        assertTrue(code.boundsInRoot.width > 0f)
        assertTrue(code.boundsInRoot.left >= badge.boundsInRoot.left && code.boundsInRoot.right <= badge.boundsInRoot.right)
        assertTrue(code.boundsInRoot.top >= badge.boundsInRoot.top && code.boundsInRoot.bottom <= badge.boundsInRoot.bottom)
        assertTrue(badge.boundsInRoot.width >= DesignTokens.lineBadgeChipSize.value)
        assertTrue(badge.boundsInRoot.height >= DesignTokens.lineBadgeChipSize.value)
    }

    @Test
    fun `badge nocturno grande coloca luna decorativa a la izquierda sin solape a escala 1_3`() {
        val lineState = mutableStateOf("B4")
        val scaleState = mutableFloatStateOf(1.0f)

        compose.setContent {
            val context = localizedContext("es", fontScale = scaleState.floatValue)
            CompositionLocalProvider(
                LocalContext provides context,
                LocalResources provides context.resources,
                LocalConfiguration provides context.resources.configuration,
                LocalDensity provides Density(context),
                LocalLineColorRegistry provides registry,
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
                val moon = compose.onNodeWithTag(LINE_BADGE_NIGHT_ICON_TAG, useUnmergedTree = true).fetchSemanticsNode()
                val code = compose.onNodeWithTag(LINE_BADGE_CODE_TAG, useUnmergedTree = true).fetchSemanticsNode()

                assertNull("$lineId@$scale: luna debe ser decorativa", moon.config.getOrNull(SemanticsProperties.ContentDescription))
                assertNull("$lineId@$scale: código no debe duplicar lectura", badge.config.getOrNull(SemanticsProperties.Text))
                compose.onAllNodesWithText(lineId).assertCountEquals(0)

                val badgeBounds = badge.boundsInRoot
                val moonBounds = moon.boundsInRoot
                val codeBounds = code.boundsInRoot

                assertTrue(
                    "$lineId@$scale: el código debe medir ancho positivo (${codeBounds.width})",
                    codeBounds.width > 0f,
                )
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
            val nightNode = compose.onNodeWithContentDescription(nightLabel).fetchSemanticsNode()
            assertNull("$locale: nocturna no duplica código", nightNode.config.getOrNull(SemanticsProperties.Text))
            // Solo la nocturna grande renderiza luna; la diurna grande no.
            compose.onAllNodesWithTag(LINE_BADGE_NIGHT_ICON_TAG, useUnmergedTree = true).assertCountEquals(1)
        }
    }
}
