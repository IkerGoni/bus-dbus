package eus.busdonostia.app.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import eus.busdonostia.app.ui.theme.DesignTokens
import eus.busdonostia.app.ui.theme.LocalSelectionTokens

private val SelectionBorder = 1.dp
private val LineFilterRing = 2.dp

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
    val width = if (showRing) LineFilterRing else SelectionBorder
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
            ProvideTextStyle(MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold), label)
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
) {
    require(selectedIndex in labels.indices)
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
                    androidx.compose.ui.unit.LayoutDirection.Ltr -> selectedPosition
                    androidx.compose.ui.unit.LayoutDirection.Rtl -> labels.lastIndex - selectedPosition
                }
                drawRoundRect(
                    color = indicator,
                    topLeft = Offset(segment * position, 0f),
                    size = Size(segment, size.height),
                    cornerRadius = CornerRadius(radius.toPx()),
                )
            },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        labels.forEachIndexed { index, label ->
            val interactionSource = remember { MutableInteractionSource() }
            val pressed by interactionSource.collectIsPressedAsState()
            val selected = index == selectedIndex
            val colors = tokens.colors(selected, pressed, enabled)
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
                Text(
                    text = label,
                    color = colors.content,
                    style = MaterialTheme.typography.labelMedium,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}
