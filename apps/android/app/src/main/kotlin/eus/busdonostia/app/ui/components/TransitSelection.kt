package eus.busdonostia.app.ui.components

import android.content.res.Configuration
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.NightsStay
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import eus.busdonostia.app.ui.theme.BusDonostiaTheme
import eus.busdonostia.app.ui.theme.DesignTokens
import eus.busdonostia.app.ui.theme.LocalSelectionTokens

internal val SelectionBorder = 1.dp
internal val SelectedBorder = 2.dp
internal const val SEGMENTED_LEADING_ICON_TAG_PREFIX = "segmented_leading_icon_"

@Composable
fun TransitSelectableChip(
    selected: Boolean,
    onClick: () -> Unit,
    label: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    leadingIcon: (@Composable () -> Unit)? = null,
    enabled: Boolean = true,
    lineFilter: Boolean = false,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val colors = LocalSelectionTokens.current.colors(selected, pressed, enabled)
    val shape = RoundedCornerShape(DesignTokens.cornerRadiusChip)
    val showRing = lineFilter && selected && enabled
    val border = if (showRing) MaterialTheme.colorScheme.primary else colors.border
    val width = if (showRing || selected) SelectedBorder else SelectionBorder
    val fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
    Row(
        modifier = modifier
            .widthIn(min = DesignTokens.touchTargetMin)
            .heightIn(min = DesignTokens.touchTargetMin)
            .clip(shape)
            .then(if (border != null) Modifier.border(width, border, shape) else Modifier)
            .background(colors.container)
            .selectable(
                selected = selected,
                enabled = enabled,
                role = Role.RadioButton,
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = DesignTokens.spacingXs),
        horizontalArrangement = Arrangement.spacedBy(DesignTokens.spacingXs, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CompositionLocalProvider(LocalContentColor provides colors.content) {
            leadingIcon?.invoke()
            ProvideTextStyle(MaterialTheme.typography.labelLarge.copy(fontWeight = fontWeight), label)
        }
    }
}

@Composable
fun TransitSegmentedControl(
    labels: List<String>,
    selectedIndex: Int,
    onSelected: (Int) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    leadingIcons: List<ImageVector?> = emptyList(),
) {
    require(selectedIndex in labels.indices)
    require(leadingIcons.isEmpty() || leadingIcons.size == labels.size)
    val tokens = LocalSelectionTokens.current
    val base = if (enabled) tokens.unselected else tokens.disabled
    val radius = DesignTokens.cornerRadiusChip
    val shape = RoundedCornerShape(radius)
    val selectedPosition by animateFloatAsState(
        targetValue = selectedIndex.toFloat(),
        animationSpec = rememberMotionSpring(),
        label = "segmentedSelection",
    )
    val indicator = if (enabled) tokens.selected.container else Color.Transparent
    val indicatorBorder = if (enabled) tokens.selected.border else null
    Row(
        modifier = modifier
            .fillMaxWidth()
            .selectableGroup()
            .clip(shape)
            .background(base.container)
            .border(SelectionBorder, checkNotNull(base.border), shape)
            .drawBehind {
                val segment = size.width / labels.size
                val position = when (layoutDirection) {
                    LayoutDirection.Ltr -> selectedPosition
                    LayoutDirection.Rtl -> labels.lastIndex - selectedPosition
                }
                val left = segment * position
                val cornerPx = radius.toPx()
                drawRoundRect(
                    color = indicator,
                    topLeft = Offset(left, 0f),
                    size = Size(segment, size.height),
                    cornerRadius = CornerRadius(cornerPx),
                )
                if (indicatorBorder != null) {
                    val strokePx = SelectedBorder.toPx()
                    val inset = strokePx / 2f
                    val innerCorner = (cornerPx - inset).coerceAtLeast(0f)
                    drawRoundRect(
                        color = indicatorBorder,
                        topLeft = Offset(left + inset, inset),
                        size = Size((segment - strokePx).coerceAtLeast(0f), (size.height - strokePx).coerceAtLeast(0f)),
                        cornerRadius = CornerRadius(innerCorner),
                        style = Stroke(width = strokePx),
                    )
                }
            },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        labels.forEachIndexed { index, label ->
            val interactionSource = remember { MutableInteractionSource() }
            val pressed by interactionSource.collectIsPressedAsState()
            val selected = index == selectedIndex
            val colors = tokens.colors(selected, pressed, enabled)
            val icon = leadingIcons.getOrNull(index)
            val textStyle = MaterialTheme.typography.labelMedium.copy(
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = DesignTokens.touchTargetMin)
                    .then(if (pressed && enabled) Modifier.background(colors.container, shape) else Modifier)
                    .selectable(
                        selected = selected,
                        enabled = enabled,
                        role = Role.RadioButton,
                        interactionSource = interactionSource,
                        indication = null,
                    ) { onSelected(index) }
                    .padding(horizontal = DesignTokens.spacingXs, vertical = DesignTokens.spacingXxs),
                contentAlignment = Alignment.Center,
            ) {
                if (icon != null) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(DesignTokens.spacingXs, Alignment.CenterHorizontally),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = colors.content,
                            modifier = Modifier
                                .size(DesignTokens.iconSmall)
                                .testTag("$SEGMENTED_LEADING_ICON_TAG_PREFIX$index"),
                        )
                        Text(
                            text = label,
                            color = colors.content,
                            style = textStyle,
                            textAlign = TextAlign.Center,
                        )
                    }
                } else {
                    Text(
                        text = label,
                        color = colors.content,
                        style = textStyle,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}

@Preview(showBackground = true)
@Preview(showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun TransitSelectionPreview() {
    BusDonostiaTheme {
        Column(
            modifier = Modifier
                .background(MaterialTheme.colorScheme.background)
                .padding(DesignTokens.spacingLg),
            verticalArrangement = Arrangement.spacedBy(DesignTokens.spacingMd),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(DesignTokens.spacingSm)) {
                TransitSelectableChip(selected = true, onClick = {}, label = { Text("5 min") })
                TransitSelectableChip(selected = false, onClick = {}, label = { Text("10 min") })
                TransitSelectableChip(selected = false, enabled = false, onClick = {}, label = { Text("15 min") })
            }
            TransitSegmentedControl(
                labels = listOf("Cercanas", "Favoritas", "Recientes"),
                selectedIndex = 0,
                onSelected = {},
            )
            TransitSegmentedControl(
                labels = listOf("Todas", "Favoritas", "Nocturnas"),
                selectedIndex = 2,
                onSelected = {},
                leadingIcons = listOf(null, Icons.Filled.Star, Icons.Outlined.NightsStay),
            )
        }
    }
}
