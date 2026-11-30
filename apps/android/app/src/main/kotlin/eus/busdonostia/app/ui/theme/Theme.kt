package eus.busdonostia.app.ui.theme

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.res.Configuration
import android.content.res.Resources
import android.graphics.Color as AndroidColor
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import eus.busdonostia.app.ui.components.LocalReducedMotion
import eus.busdonostia.app.ui.components.rememberSystemReducedMotion

val LocalStatusColors = staticCompositionLocalOf { LightStatusColors }

/** Scrims de barra de navegación para API 26–28 (equivalentes a los de AndroidX EdgeToEdge). */
internal val LightNavBarScrim = AndroidColor.argb(0xE6, 0xFF, 0xFF, 0xFF)
internal val DarkNavBarScrim = AndroidColor.argb(0x80, 0x1B, 0x1B, 0x1B)

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/**
 * Configura edge-to-edge compatible con API 26–36 sin opt-outs ni colores de barra obsoletos propios.
 *
 * - API 26–28: barra de estado transparente y scrim claro/oscuro en la barra de navegación.
 * - API 29–36: barras transparentes con contraste del sistema activo en navegación de 3 botones
 *   (la navegación por gestos permanece transparente) y modo de cutout `ALWAYS` en API 30+.
 *
 * @param darkTheme Cuando es `null`, detecta el modo noche desde `Resources.configuration`.
 */
internal fun ComponentActivity.enableBusDonostiaEdgeToEdge(darkTheme: Boolean? = null) {
    val detectDark: (Resources) -> Boolean = if (darkTheme != null) {
        { darkTheme }
    } else {
        { resources ->
            (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        }
    }
    enableEdgeToEdge(
        statusBarStyle = SystemBarStyle.auto(
            lightScrim = AndroidColor.TRANSPARENT,
            darkScrim = AndroidColor.TRANSPARENT,
            detectDarkMode = detectDark,
        ),
        navigationBarStyle = SystemBarStyle.auto(
            lightScrim = LightNavBarScrim,
            darkScrim = DarkNavBarScrim,
            detectDarkMode = detectDark,
        ),
    )
}

@Composable
fun BusDonostiaTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val view = LocalView.current
    if (!view.isInEditMode) {
        DisposableEffect(view, darkTheme) {
            val activity = view.context.findActivity()
            if (activity is ComponentActivity) {
                activity.enableBusDonostiaEdgeToEdge(darkTheme = darkTheme)
            } else if (activity != null) {
                val controller = WindowCompat.getInsetsController(activity.window, view)
                controller.isAppearanceLightStatusBars = !darkTheme
                controller.isAppearanceLightNavigationBars = !darkTheme
            }
            onDispose {}
        }
    }

    val colorScheme = if (darkTheme) DarkScheme else LightScheme

    CompositionLocalProvider(
        LocalStatusColors provides if (darkTheme) DarkStatusColors else LightStatusColors,
        LocalSelectionTokens provides if (darkTheme) SelectionTokens.Dark else SelectionTokens.Light,
        LocalDarkTheme provides darkTheme,
        // Accesibilidad real: conecta "Quitar animaciones" (ANIMATOR_DURATION_SCALE == 0) con todo el pipeline de motion.
        LocalReducedMotion provides rememberSystemReducedMotion(),
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            shapes = AppShapes,
            typography = AppTypography,
        ) {
            CompositionLocalProvider(LocalContentColor provides colorScheme.onSurface, content = content)
        }
    }
}
