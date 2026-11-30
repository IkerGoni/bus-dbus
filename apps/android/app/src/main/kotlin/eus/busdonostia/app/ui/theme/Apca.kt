package eus.busdonostia.app.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.colorspace.ColorSpaces
import kotlin.math.abs
import kotlin.math.pow

/** Signed lightness contrast as defined by APCA 0.0.98G-4g for opaque sRGB colors. */
fun apcaLc(text: Color, background: Color): Double {
    fun luminance(color: Color): Double {
        val srgb = color.convert(ColorSpaces.Srgb)
        return 0.2126729 * srgb.red.toDouble().pow(2.4) +
            0.7151522 * srgb.green.toDouble().pow(2.4) +
            0.0721750 * srgb.blue.toDouble().pow(2.4)
    }

    fun clampNearBlack(y: Double): Double =
        if (y < 0.022) y + (0.022 - y).pow(1.414) else y

    val textY = clampNearBlack(luminance(text))
    val backgroundY = clampNearBlack(luminance(background))
    if (abs(backgroundY - textY) < 0.0005) return 0.0
    if (backgroundY > textY) {
        val contrast = (backgroundY.pow(0.56) - textY.pow(0.57)) * 1.14
        return if (contrast < 0.1) 0.0 else (contrast - 0.027) * 100.0
    }
    val contrast = (backgroundY.pow(0.65) - textY.pow(0.62)) * 1.14
    return if (contrast > -0.1) 0.0 else (contrast + 0.027) * 100.0
}
