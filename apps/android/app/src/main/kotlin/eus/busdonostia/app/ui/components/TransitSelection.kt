package eus.busdonostia.app.ui.components

import android.content.res.Configuration
import androidx.compose.animation.core.Animatable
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import eus.busdonostia.app.R
import eus.busdonostia.app.ui.theme.BusDonostiaTheme
import eus.busdonostia.app.ui.theme.DesignTokens
import eus.busdonostia.app.ui.theme.LocalSelectionTokens
import kotlinx.coroutines.launch

internal val SelectionBorder = 1.dp
internal val SelectedBorder = 2.dp
internal const val SEGMENTED_LEADING_ICON_TAG_PREFIX = "segmented_leading_icon_"

/**
 * Reparte `totalWidth` entre `desiredWidths.size` segmentos:
 * - Si el reparto equitativo ya cubre todos los anchos naturales, mantiene segmentos iguales.
 * - Si algún segmento necesita más ancho (p. ej. con icono a 1.3x en 288 dp), garantiza cada ancho
 *   natural (y al menos `minWidth`) y reparte el sobrante elevando los más estrechos (water-filling).
 * - Si la suma de anchos naturales supera `totalWidth`, respeta `minWidth` cuando cabe y reparte el
 *   resto proporcionalmente al exceso de cada segmento.
 */
internal fun computeSegmentWidths(
    totalWidth: Int,
    desiredWidths: IntArray,
    minWidth: Int,
): IntArray {
    val n = desiredWidths.size
    if (n == 0 || totalWidth <= 0) return IntArray(n)
    val baseEqual = totalWidth / n
    val remainderEqual = totalWidth % n
    if (desiredWidths.all { it <= baseEqual }) {
        return IntArray(n) { i -> baseEqual + if (i < remainderEqual) 1 else 0 }
    }

    val effectiveMin = minOf(minWidth, baseEqual)
    val needed = IntArray(n) { i -> maxOf(desiredWidths[i], effectiveMin) }
    val neededSum = needed.sum()

    if (neededSum <= totalWidth) {
        val widths = needed.copyOf()
        var slack = totalWidth - neededSum
        while (slack > 0) {
            val lowest = widths.min()
            var nextHigher = Int.MAX_VALUE
            var lowestCount = 0
            for (w in widths) {
                if (w == lowest) {
                    lowestCount++
                } else if (w < nextHigher) {
                    nextHigher = w
                }
            }
            val maxRaisePerSlot = if (nextHigher == Int.MAX_VALUE) Int.MAX_VALUE else nextHigher - lowest
            val raise = minOf(maxRaisePerSlot, slack / lowestCount)
            if (raise > 0) {
                for (i in widths.indices) {
                    if (widths[i] == lowest) {
                        widths[i] += raise
                        slack -= raise
                    }
                }
            } else {
                for (i in widths.indices) {
                    if (slack == 0) break
                    if (widths[i] == lowest) {
                        widths[i]++
                        slack--
                    }
                }
            }
        }
        return widths
    }

    val baseTotal = effectiveMin * n
    val distributable = (totalWidth - baseTotal).coerceAtLeast(0)
    val excess = IntArray(n) { i -> (needed[i] - effectiveMin).coerceAtLeast(0) }
    val excessSum = excess.sum()
    val widths = IntArray(n) { effectiveMin }
    if (excessSum > 0 && distributable > 0) {
        var assigned = 0
        for (i in widths.indices) {
            val share = (distributable.toLong() * excess[i] / excessSum).toInt()
            widths[i] += share
            assigned += share
        }
        var leftover = distributable - assigned
        var idx = 0
        while (leftover > 0) {
            widths[idx % n]++
            leftover--
            idx++
        }
    }
    return widths
}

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

private class SegmentBoundsHolder(count: Int) {
    val lefts = IntArray(count)
    val widths = IntArray(count)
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
    val reducedMotion = LocalReducedMotion.current
    val springSpec = rememberMotionSpring<Float>()

    val bounds = remember(labels.size) { SegmentBoundsHolder(labels.size) }
    var layoutTick by remember(labels.size) { mutableIntStateOf(0) }
    var previousSelected by remember(labels.size) { mutableIntStateOf(selectedIndex) }
    var indicatorInitialized by remember(labels.size) { mutableStateOf(false) }
    val indicatorLeft = remember(labels.size) { Animatable(0f) }
    val indicatorWidth = remember(labels.size) { Animatable(0f) }

    LaunchedEffect(selectedIndex, layoutTick, reducedMotion) {
        val targetLeft = bounds.lefts[selectedIndex].toFloat()
        val targetWidth = bounds.widths[selectedIndex].toFloat()
        if (targetWidth <= 0f) return@LaunchedEffect
        val animate = indicatorInitialized && !reducedMotion && previousSelected != selectedIndex
        previousSelected = selectedIndex
        if (!animate) {
            indicatorLeft.snapTo(targetLeft)
            indicatorWidth.snapTo(targetWidth)
            indicatorInitialized = true
        } else {
            launch { indicatorLeft.animateTo(targetLeft, springSpec) }
            launch { indicatorWidth.animateTo(targetWidth, springSpec) }
        }
    }

    val indicator = if (enabled) tokens.selected.container else Color.Transparent
    val indicatorBorder = if (enabled) tokens.selected.border else null
    Layout(
        content = {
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
        },
        modifier = modifier
            .fillMaxWidth()
            .selectableGroup()
            .clip(shape)
            .background(base.container)
            .border(SelectionBorder, checkNotNull(base.border), shape)
            .drawBehind {
                val drawLeft = if (indicatorInitialized) indicatorLeft.value else bounds.lefts[selectedIndex].toFloat()
                val drawWidth = if (indicatorInitialized) indicatorWidth.value else bounds.widths[selectedIndex].toFloat()
                if (drawWidth <= 0f) return@drawBehind
                val cornerPx = radius.toPx()
                drawRoundRect(
                    color = indicator,
                    topLeft = Offset(drawLeft, 0f),
                    size = Size(drawWidth, size.height),
                    cornerRadius = CornerRadius(cornerPx),
                )
                if (indicatorBorder != null) {
                    val strokePx = SelectedBorder.toPx()
                    val inset = strokePx / 2f
                    val innerCorner = (cornerPx - inset).coerceAtLeast(0f)
                    drawRoundRect(
                        color = indicatorBorder,
                        topLeft = Offset(drawLeft + inset, inset),
                        size = Size((drawWidth - strokePx).coerceAtLeast(0f), (size.height - strokePx).coerceAtLeast(0f)),
                        cornerRadius = CornerRadius(innerCorner),
                        style = Stroke(width = strokePx),
                    )
                }
            },
    ) { measurables, constraints ->
        val minTouchPx = DesignTokens.touchTargetMin.roundToPx()
        val desiredWidths = IntArray(measurables.size) { i ->
            measurables[i].maxIntrinsicWidth(Constraints.Infinity)
        }
        val totalWidth = if (constraints.hasBoundedWidth) {
            constraints.maxWidth
        } else {
            desiredWidths.sum().coerceAtLeast(minTouchPx * measurables.size)
        }.coerceIn(constraints.minWidth, constraints.maxWidth)
        val segmentWidths = computeSegmentWidths(totalWidth, desiredWidths, minTouchPx)
        val effectiveMinHeight = minOf(minTouchPx, constraints.maxHeight).coerceAtLeast(constraints.minHeight)
        val intrinsicHeight = measurables.indices.maxOfOrNull { i ->
            measurables[i].maxIntrinsicHeight(segmentWidths[i])
        } ?: 0
        val targetMinHeight = intrinsicHeight.coerceIn(effectiveMinHeight, constraints.maxHeight)
        // Una sola llamada a measure() por hijo, respetando siempre min <= max del padre.
        val placeables = measurables.mapIndexed { i, measurable ->
            measurable.measure(
                Constraints(
                    minWidth = segmentWidths[i],
                    maxWidth = segmentWidths[i],
                    minHeight = targetMinHeight,
                    maxHeight = constraints.maxHeight,
                ),
            )
        }
        val height = placeables.maxOfOrNull { it.height }
            ?.coerceIn(effectiveMinHeight, constraints.maxHeight)
            ?: effectiveMinHeight
        layout(totalWidth, height) {
            var x = 0
            var changed = false
            placeables.forEachIndexed { i, placeable ->
                val placedLeft = when (layoutDirection) {
                    LayoutDirection.Ltr -> x
                    LayoutDirection.Rtl -> totalWidth - x - segmentWidths[i]
                }
                if (bounds.lefts[i] != placedLeft || bounds.widths[i] != segmentWidths[i]) {
                    bounds.lefts[i] = placedLeft
                    bounds.widths[i] = segmentWidths[i]
                    changed = true
                }
                placeable.place(placedLeft, (height - placeable.height) / 2)
                x += segmentWidths[i]
            }
            if (changed) {
                layoutTick++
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
                TransitSelectableChip(
                    selected = true,
                    onClick = {},
                    label = { Text(stringResource(R.string.alert_minutes_chip, 5)) },
                )
                TransitSelectableChip(
                    selected = false,
                    onClick = {},
                    label = { Text(stringResource(R.string.alert_minutes_chip, 10)) },
                )
                TransitSelectableChip(
                    selected = false,
                    enabled = false,
                    onClick = {},
                    label = { Text(stringResource(R.string.alert_minutes_chip, 15)) },
                )
            }
            TransitSegmentedControl(
                labels = listOf(
                    stringResource(R.string.stops_tab_nearby),
                    stringResource(R.string.stops_tab_favorites),
                    stringResource(R.string.stops_tab_recents),
                ),
                selectedIndex = 0,
                onSelected = {},
            )
            TransitSegmentedControl(
                labels = listOf(
                    stringResource(R.string.filter_all),
                    stringResource(R.string.stops_tab_favorites),
                    stringResource(R.string.lines_filter_night),
                ),
                selectedIndex = 2,
                onSelected = {},
                leadingIcons = listOf(null, Icons.Filled.Star, Icons.Outlined.NightsStay),
            )
        }
    }
}
