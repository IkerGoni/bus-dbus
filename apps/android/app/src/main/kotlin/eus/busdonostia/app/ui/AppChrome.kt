package eus.busdonostia.app.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import eus.busdonostia.app.ui.theme.DesignTokens

internal val LocalAppSnackbarHostState = staticCompositionLocalOf<SnackbarHostState?> { null }

/** Protección sobre las listas que se desplazan bajo la cabecera fija. */
@Composable
internal fun ScreenChrome(content: @Composable ColumnScope.() -> Unit) {
    val colors = MaterialTheme.colorScheme
    val solid = colors.surface
    val trailing = solid.copy(alpha = DesignTokens.chromeHeaderTrailingAlpha)
    Column(
        Modifier.fillMaxWidth().zIndex(2f).drawWithCache {
            val fadeBottom = size.height + DesignTokens.spacingMd.toPx()
            val scrim = Brush.verticalGradient(
                0f to solid,
                (size.height / fadeBottom) to trailing,
                1f to Color.Transparent,
                endY = fadeBottom,
            )
            onDrawBehind { drawRect(scrim, size = Size(size.width, fadeBottom)) }
        },
        content = content,
    )
}

@Composable
internal fun StickySectionChrome(canScrollBackward: Boolean, content: @Composable () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth().zIndex(1f),
        color = colors.surfaceContainerLow.copy(alpha = DesignTokens.stickyHeaderAlpha),
        contentColor = colors.onSurfaceVariant,
    ) {
        Column {
            content()
            if (canScrollBackward) {
                HorizontalDivider(color = colors.outlineVariant)
            } else {
                Spacer(Modifier.height(1.dp))
            }
        }
    }
}
