package eus.busdonostia.app.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.materialkolor.hct.Hct
import eus.busdonostia.app.TestData
import eus.busdonostia.app.ui.components.SelectedBorder
import eus.busdonostia.app.ui.components.SelectionBorder
import eus.busdonostia.app.ui.components.effectiveLineBadgeBorder
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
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
        assertTrue("Selected border stroke must exceed unselected stroke", SelectedBorder > SelectionBorder)
        val cases = listOf(
            Triple("Light", SelectionTokens.Light, LightScheme.primary to (87.0..93.0)),
            Triple("Dark", SelectionTokens.Dark, DarkScheme.primary to (27.0..33.0)),
        )
        for ((mode, tokens, expectation) in cases) {
            val (ctaPrimary, expectedToneRange) = expectation
            assertContrast("$mode unselected", tokens.unselected.content, tokens.unselected.container, 60.0)
            assertContrast("$mode pressed", tokens.pressed.content, tokens.pressed.container, 65.0)
            assertContrast("$mode selected", tokens.selected.content, tokens.selected.container, 60.0)
            val disabled = abs(apcaLc(tokens.disabled.content, tokens.disabled.container))
            assertTrue("$mode disabled: $disabled", disabled in 25.0..38.0)

            // Tonal selection contract (~HCT 90 in light, ~HCT 30 in dark), reserving saturated fill to primary CTA.
            val selectedTone = Hct.fromInt(tokens.selected.container.toArgb()).tone
            val unselectedTone = Hct.fromInt(tokens.unselected.container.toArgb()).tone
            val ctaTone = Hct.fromInt(ctaPrimary.toArgb()).tone
            assertTrue("$mode selected tonal target: $selectedTone not in $expectedToneRange", selectedTone in expectedToneRange)
            assertTrue("$mode selected vs unselected tone delta: $selectedTone / $unselectedTone", abs(selectedTone - unselectedTone) >= 4.0)
            assertTrue("$mode selected must stay distinct from CTA fill ($selectedTone vs $ctaTone)", abs(selectedTone - ctaTone) >= 40.0)

            // Non-color-only cue: high-contrast border present on selected with strong luminance jump vs unselected border.
            val selectedBorder = checkNotNull(tokens.selected.border) { "$mode selected must define a border" }
            val unselectedBorder = checkNotNull(tokens.unselected.border) { "$mode unselected must define a border" }
            assertContrast("$mode selected border on selected container", selectedBorder, tokens.selected.container, 45.0)
            assertContrast("$mode selected border on unselected container", selectedBorder, tokens.unselected.container, 45.0)
            val selectedBorderTone = Hct.fromInt(selectedBorder.toArgb()).tone
            val unselectedBorderTone = Hct.fromInt(unselectedBorder.toArgb()).tone
            assertTrue(
                "$mode border luminance jump: $selectedBorderTone vs $unselectedBorderTone",
                abs(selectedBorderTone - unselectedBorderTone) >= 35.0,
            )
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

    /**
     * Contraste APCA de `[☾ B4]` en las cuatro combinaciones de fondo (`Light`/`Dark` × `unselected`/`selected`)
     * con los colores efectivos de producción (`LineColorRegistry`, `effectiveLineBadgeBorder` y `SelectionTokens`):
     * - Texto y luna (`b4.content`) sobre `b4.container`: |Lc| ≥ 72 (cota de legibilidad de badge).
     * - En claro (`unselected` tono 95, `selected` tono 90): el propio contenedor índigo (tono 22) ofrece
     *   separación directa de forma |Lc| ≥ 70 sin borde adicional.
     * - En oscuro (`unselected` tono 18, `selected` tono 30): el contenedor índigo (tono 22) es próximo al
     *   fondo, por lo que producción añade un borde lunar claro (1 dp, HCT tono 78) que garantiza |Lc| ≥ 45
     *   (cota APCA para contornos/componentes UI no textuales) tanto frente al fondo como frente al interior.
     */
    @Test
    fun nocturnalB4ContrastAcrossAllFourSelectionBackgrounds() {
        val registry = LineColorRegistry.from(TestData.catalog)
        val combinations = listOf(
            Triple("Light unselected", false, SelectionTokens.Light.unselected.container),
            Triple("Light selected", false, SelectionTokens.Light.selected.container),
            Triple("Dark unselected", true, SelectionTokens.Dark.unselected.container),
            Triple("Dark selected", true, SelectionTokens.Dark.selected.container),
        )
        for ((label, darkTheme, background) in combinations) {
            val b4 = registry.colors("B4", darkTheme)
            assertTrue("$label: B4 must be nocturnal", b4.nocturnal)
            // Texto "B4" y luna decorativa comparten b4.content sobre b4.container.
            assertContrast("$label [☾ B4] content on badge", b4.content, b4.container, 72.0)

            val effectiveBorder = effectiveLineBadgeBorder(b4, darkTheme)
            if (!darkTheme) {
                assertNull("$label: light nocturnal badge needs no extra border", effectiveBorder)
                assertContrast("$label [☾ B4] shape on background", b4.container, background, 70.0)
            } else {
                assertNotNull("$label: dark nocturnal badge requires effective boundary border", effectiveBorder)
                assertContrast("$label [☾ B4] border on background", effectiveBorder!!, background, 45.0)
                assertContrast("$label [☾ B4] border on badge container", effectiveBorder, b4.container, 45.0)
            }
        }
    }

    private fun assertContrast(label: String, text: Color, background: Color, minimum: Double) {
        val contrast = apcaLc(text, background)
        assertTrue("$label: Lc $contrast, esperado ≥ $minimum", abs(contrast) >= minimum)
    }
}
