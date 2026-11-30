package eus.busdonostia.app.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import com.materialkolor.hct.Hct

internal fun hctColor(hue: Double, chroma: Double, tone: Double): Color =
    Color(Hct.from(hue, chroma, tone).toInt())

@Immutable
data class SelectionColors(
    val container: Color,
    val border: Color?,
    val content: Color,
)

@Immutable
data class SelectionTokens(
    val unselected: SelectionColors,
    val pressed: SelectionColors,
    val selected: SelectionColors,
    val disabled: SelectionColors,
) {
    fun colors(selected: Boolean, pressed: Boolean, enabled: Boolean): SelectionColors = when {
        !enabled -> disabled
        pressed -> this.pressed
        selected -> this.selected
        else -> unselected
    }

    companion object {
        val Light = SelectionTokens(
            unselected = SelectionColors(hctColor(245.0, 6.0, 95.0), hctColor(245.0, 10.0, 74.0), hctColor(245.0, 14.0, 28.0)),
            pressed = SelectionColors(hctColor(245.0, 12.0, 88.0), hctColor(245.0, 18.0, 56.0), hctColor(245.0, 18.0, 18.0)),
            selected = SelectionColors(hctColor(250.0, 44.0, 28.0), null, hctColor(250.0, 6.0, 98.0)),
            // Tone 62 yields Lc 45.7 after sRGB conversion. Tone 70 keeps disabled text in the 25–38 band.
            disabled = SelectionColors(hctColor(245.0, 2.0, 94.0), hctColor(245.0, 4.0, 86.0), hctColor(245.0, 4.0, 70.0)),
        )

        val Dark = SelectionTokens(
            unselected = SelectionColors(hctColor(245.0, 8.0, 18.0), hctColor(245.0, 10.0, 34.0), hctColor(245.0, 8.0, 86.0)),
            pressed = SelectionColors(hctColor(245.0, 12.0, 25.0), hctColor(245.0, 16.0, 48.0), hctColor(245.0, 8.0, 92.0)),
            selected = SelectionColors(hctColor(250.0, 36.0, 82.0), null, hctColor(250.0, 22.0, 12.0)),
            // Tone 44 yields |Lc| 21.5 after sRGB conversion.
            disabled = SelectionColors(hctColor(245.0, 4.0, 13.0), hctColor(245.0, 4.0, 22.0), hctColor(245.0, 4.0, 48.0)),
        )
    }
}

val LocalSelectionTokens = staticCompositionLocalOf { SelectionTokens.Light }
val LocalDarkTheme = staticCompositionLocalOf { false }
