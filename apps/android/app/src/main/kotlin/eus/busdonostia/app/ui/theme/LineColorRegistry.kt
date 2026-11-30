package eus.busdonostia.app.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import com.materialkolor.hct.Hct
import eus.busdonostia.app.domain.Catalog

@Immutable
data class LineBadgeColors(
    val container: Color,
    val content: Color,
    val border: Color?,
    val nocturnal: Boolean,
)

/** Precomputed from the bundled Dbus catalog and indexed by the public line code. */
@Immutable
class LineColorRegistry private constructor(
    private val light: Map<String, LineBadgeColors>,
    private val dark: Map<String, LineBadgeColors>,
) {
    fun colors(lineId: String, darkTheme: Boolean): LineBadgeColors {
        val entries = if (darkTheme) dark else light
        return entries[lineId] ?: if (lineId.isNightLine()) Night else if (darkTheme) DarkNeutral else LightNeutral
    }

    companion object {
        private val LightBorder = Color.Black.copy(alpha = DesignTokens.lineBadgeBorderAlpha)
        private val Night = LineBadgeColors(hctColor(260.0, 38.0, 22.0), hctColor(260.0, 6.0, 96.0), null, true)
        private val LightNeutral = LineBadgeColors(hctColor(245.0, 12.0, 34.0), hctColor(245.0, 6.0, 98.0), LightBorder, false)
        private val DarkNeutral = LineBadgeColors(hctColor(245.0, 12.0, 38.0), hctColor(245.0, 6.0, 98.0), null, false)
        val Empty = LineColorRegistry(emptyMap(), emptyMap())

        fun from(catalog: Catalog): LineColorRegistry {
            val light = mutableMapOf<String, LineBadgeColors>()
            val dark = mutableMapOf<String, LineBadgeColors>()
            for (line in catalog.lines) {
                val source = line.colorArgb?.let { Hct.fromInt(it or 0xFF000000.toInt()) }
                light[line.cod] = normalize(line.cod, source, darkTheme = false)
                dark[line.cod] = normalize(line.cod, source, darkTheme = true)
            }
            return LineColorRegistry(light.toMap(), dark.toMap())
        }

        private fun normalize(lineId: String, source: Hct?, darkTheme: Boolean): LineBadgeColors {
            if (lineId.isNightLine()) return Night
            if (source == null) return if (darkTheme) DarkNeutral else LightNeutral
            val hue = source.hue
            if (hue in 65.0..120.0) {
                return LineBadgeColors(
                    container = hctColor(hue, source.chroma.coerceAtLeast(48.0), 83.0),
                    content = hctColor(hue, 18.0, 10.0),
                    border = null,
                    nocturnal = false,
                )
            }
            return LineBadgeColors(
                container = hctColor(hue, source.chroma.coerceIn(34.0, 66.0), if (darkTheme) 38.0 else 34.0),
                content = hctColor(hue, 6.0, 98.0),
                border = if (darkTheme) null else LightBorder,
                nocturnal = false,
            )
        }
    }
}

private fun String.isNightLine(): Boolean = startsWith('B') && drop(1).toIntOrNull()?.let { it in 1..10 } == true

val LocalLineColorRegistry = staticCompositionLocalOf { LineColorRegistry.Empty }
