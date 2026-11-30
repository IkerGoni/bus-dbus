package eus.busdonostia.app.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.materialkolor.hct.Hct
import eus.busdonostia.app.TestData
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ApcaContrastTest {
    @Test
    fun standardSrgbReferencePairs() {
        assertEquals(106.04, apcaLc(Color.Black, Color.White), 0.01)
        assertEquals(-107.88, apcaLc(Color.White, Color.Black), 0.01)
        assertEquals(0.0, apcaLc(Color.White, Color.White), 0.0)
    }

    @Test
    fun selectionPolarityAndContrast() {
        for ((mode, tokens) in listOf("Light" to SelectionTokens.Light, "Dark" to SelectionTokens.Dark)) {
            assertContrast("$mode unselected", tokens.unselected.content, tokens.unselected.container, 60.0)
            assertContrast("$mode pressed", tokens.pressed.content, tokens.pressed.container, 65.0)
            assertContrast("$mode selected", tokens.selected.content, tokens.selected.container, 60.0)
            val disabled = abs(apcaLc(tokens.disabled.content, tokens.disabled.container))
            assertTrue("$mode disabled: $disabled", disabled in 25.0..38.0)
            val selectedTone = Hct.fromInt(tokens.selected.container.toArgb()).tone
            val unselectedTone = Hct.fromInt(tokens.unselected.container.toArgb()).tone
            assertTrue("$mode tone shift: $selectedTone / $unselectedTone", abs(selectedTone - unselectedTone) >= 50.0)
        }
    }

    @Test
    fun chromeCtasAndSectionMetadataStayLegible() {
        assertTrue(Hct.fromInt(DarkScheme.onSurfaceVariant.toArgb()).tone >= 76.0)
        for ((mode, scheme) in listOf("Light" to LightScheme, "Dark" to DarkScheme)) {
            assertContrast("$mode primary CTA", scheme.onPrimary, scheme.primary, 60.0)
            assertContrast("$mode back icon", scheme.onSurface, scheme.background, 60.0)
            assertContrast("$mode settings icon", scheme.onSurfaceVariant, scheme.background, 60.0)
            assertContrast("$mode section metadata", scheme.onSurfaceVariant, scheme.surfaceContainerLow, 50.0)
        }
    }

    @Test
    fun everyPackagedLineBadgeHasContrast() {
        val catalog = TestData.catalog
        val registry = LineColorRegistry.from(catalog)
        assertTrue(catalog.lines.isNotEmpty())
        for (line in catalog.lines) {
            for (darkTheme in listOf(false, true)) {
                val colors = registry.colors(line.cod, darkTheme)
                assertContrast("${line.cod} dark=$darkTheme", colors.content, colors.container, 72.0)
            }
        }
    }

    @Test
    fun warmAndNightRoutesRetainTheirMeaningInBothThemes() {
        val registry = LineColorRegistry.from(TestData.catalog)
        val warmLight = registry.colors("26", darkTheme = false)
        assertEquals(warmLight, registry.colors("26", darkTheme = true))
        val warmHct = Hct.fromInt(warmLight.container.toArgb())
        assertTrue("L26 hue=${warmHct.hue}, tone=${warmHct.tone}", warmHct.hue in 65.0..120.0 && warmHct.tone in 82.0..84.0)
        assertTrue(apcaLc(warmLight.content, warmLight.container) >= 70.0)

        val b4 = registry.colors("B4", darkTheme = false)
        assertTrue(b4.nocturnal)
        (1..10).forEach { n -> assertEquals(b4, registry.colors("B$n", darkTheme = true)) }
    }

    private fun assertContrast(label: String, text: Color, background: Color, minimum: Double) {
        val contrast = apcaLc(text, background)
        assertTrue("$label: Lc $contrast, esperado ≥ $minimum", abs(contrast) >= minimum)
    }
}
