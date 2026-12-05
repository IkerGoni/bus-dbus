package eus.busdonostia.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.NightsStay
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import eus.busdonostia.app.R
import eus.busdonostia.app.domain.ArrivalSource
import eus.busdonostia.app.ui.theme.BusDonostiaTheme
import eus.busdonostia.app.ui.theme.CountdownRow
import eus.busdonostia.app.ui.theme.DesignTokens
import eus.busdonostia.app.ui.theme.LineBadgeColors
import eus.busdonostia.app.ui.theme.LocalDarkTheme
import eus.busdonostia.app.ui.theme.LocalLineColorRegistry
import eus.busdonostia.app.ui.theme.LocalStatusColors
import eus.busdonostia.app.ui.theme.MonoFamily
import eus.busdonostia.app.ui.theme.hctColor

internal data class LineBadgeMeasuredLayout(
    val badgeBounds: Rect?,
    val moonBounds: Rect?,
    val codeBounds: Rect?,
    val codeTextLayout: TextLayoutResult?,
)

internal val LocalLineBadgeLayoutProbe =
    staticCompositionLocalOf<((lineId: String, layout: LineBadgeMeasuredLayout) -> Unit)?> { null }

// Borde lunar claro en modo oscuro: separa el contenedor nocturno (HCT tono 22) de fondos y selecciones oscuras (tonos 18–30).
private val NocturnalDarkBorder = hctColor(260.0, 20.0, 78.0)

internal fun effectiveLineBadgeBorder(colors: LineBadgeColors, darkTheme: Boolean): Color? =
    colors.border ?: if (darkTheme && colors.nocturnal) NocturnalDarkBorder else null

@Composable
fun lineColor(lineId: String): Color =
    LocalLineColorRegistry.current.colors(lineId, LocalDarkTheme.current).container

/**
 * Distintivo oficial de línea Dbus con tamaño mínimo en alto y ancho (`size` por defecto 28 dp,
 * 40 dp en cabeceras/Hero). Las nocturnas muestran `[☾ B4]` solo en tamaño grande (`>= lineBadgeLarge`);
 * en compacto se reconocen por su paleta nocturna y prefijo `B`.
 */
@Composable
fun LineBadge(
    lineId: String,
    modifier: Modifier = Modifier,
    size: Dp = DesignTokens.lineBadgeSize,
) {
    val darkTheme = LocalDarkTheme.current
    val colors = LocalLineColorRegistry.current.colors(lineId, darkTheme)
    val isLarge = size >= DesignTokens.lineBadgeLarge
    val showNightMoon = colors.nocturnal && isLarge
    val description = if (colors.nocturnal) {
        stringResource(R.string.a11y_line_night, lineId)
    } else {
        stringResource(R.string.a11y_line, lineId)
    }
    val corner = when {
        isLarge -> DesignTokens.cornerRadiusBanner
        size > DesignTokens.lineBadgeSize -> DesignTokens.cornerRadiusBanner
        else -> DesignTokens.cornerRadiusChip
    }
    val fontSize = when {
        isLarge && lineId.length <= 2 -> DesignTokens.lineBadgeLargeFontSize
        isLarge -> DesignTokens.lineBadgeRegularFontSize
        lineId.length > 2 -> DesignTokens.lineBadgeCompactFontSize
        else -> DesignTokens.lineBadgeRegularFontSize
    }
    val horizontalPadding = if (isLarge) DesignTokens.spacingSm else DesignTokens.spacingXs
    val shape = RoundedCornerShape(corner)
    val effectiveBorder = effectiveLineBadgeBorder(colors, darkTheme)
    val border = effectiveBorder?.let { Modifier.border(1.dp, it, shape) } ?: Modifier
    val layoutProbe = LocalLineBadgeLayoutProbe.current
    val probeState = if (layoutProbe != null) {
        remember(lineId, showNightMoon) {
            object {
                var badgeBounds: Rect? = null
                var moonBounds: Rect? = null
                var codeBounds: Rect? = null
                var codeTextLayout: TextLayoutResult? = null

                fun emit() {
                    layoutProbe(
                        lineId,
                        LineBadgeMeasuredLayout(
                            badgeBounds = badgeBounds,
                            moonBounds = if (showNightMoon) moonBounds else null,
                            codeBounds = codeBounds,
                            codeTextLayout = codeTextLayout,
                        ),
                    )
                }
            }
        }
    } else {
        null
    }
    Box(
        modifier = modifier
            .sizeIn(minWidth = size, minHeight = size)
            // clearAndSetSemantics (sin mergeDescendants) limpia la lectura duplicada del código y permite
            // que un padre seleccionable (p. ej. TransitSelectableChip) fusione el nombre en un único nodo.
            .clearAndSetSemantics { contentDescription = description }
            .then(
                if (probeState != null) {
                    Modifier.onGloballyPositioned { coords ->
                        probeState.badgeBounds = coords.boundsInRoot()
                        probeState.emit()
                    }
                } else {
                    Modifier
                },
            )
            .clip(shape)
            .background(colors.container)
            .then(border)
            .padding(horizontal = horizontalPadding, vertical = 2.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(DesignTokens.spacingXs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (showNightMoon) {
                Icon(
                    imageVector = Icons.Outlined.NightsStay,
                    contentDescription = null,
                    tint = colors.content,
                    modifier = Modifier
                        .size(DesignTokens.iconSmall)
                        .then(
                            if (probeState != null) {
                                Modifier.onGloballyPositioned { coords ->
                                    probeState.moonBounds = coords.boundsInRoot()
                                    probeState.emit()
                                }
                            } else {
                                Modifier
                            },
                        ),
                )
            }
            Text(
                text = lineId,
                color = colors.content,
                fontFamily = MonoFamily,
                fontWeight = FontWeight.Bold,
                fontSize = fontSize,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontFeatureSettings = "tnum",
                    lineHeight = TextUnit.Unspecified,
                ),
                maxLines = 1,
                softWrap = false,
                onTextLayout = if (probeState != null) {
                    { result ->
                        probeState.codeTextLayout = result
                        probeState.emit()
                    }
                } else {
                    null
                },
                modifier = if (probeState != null) {
                    Modifier.onGloballyPositioned { coords ->
                        probeState.codeBounds = coords.boundsInRoot()
                        probeState.emit()
                    }
                } else {
                    Modifier
                },
            )
        }
    }
}

/**
 * Estrella 48×48 dp: `interactionSource` conectado a `IconToggleButton` y `pressScale`,
 * escala normalizada `1.0f` en reposo con pulso elástico `1.0 → 1.15 → 1.0` al activar,
 * rotación `72°`, transición de color y háptica `LongPress`.
 */
@Composable
fun FavoriteStar(
    checked: Boolean,
    onToggle: () -> Unit,
    description: String,
    modifier: Modifier = Modifier,
) {
    val motion = rememberEffectiveMotionTokens()
    val reducedMotion = LocalReducedMotion.current
    val interactionSource = remember { MutableInteractionSource() }
    val hapticFeedback = LocalHapticFeedback.current
    val springSpec = rememberMotionSpring<Float>(bouncy = true)
    val popScale = remember { Animatable(1f) }
    var previousChecked by remember { mutableStateOf(checked) }

    LaunchedEffect(checked) {
        if (checked && !previousChecked && !reducedMotion && motion.arrivalsStateFadeInMs > 0) {
            popScale.animateTo(
                targetValue = 1f,
                animationSpec = keyframes {
                    durationMillis = motion.arrivalsStateFadeInMs
                    motion.favoriteStarMinScale at 0
                    motion.favoriteStarPeakScale at (motion.arrivalsStateFadeInMs / 2)
                    1f at motion.arrivalsStateFadeInMs
                },
            )
        } else {
            popScale.snapTo(1f)
        }
        previousChecked = checked
    }

    val rotation by animateFloatAsState(
        targetValue = if (checked) motion.favoriteStarRotationDeg else 0f,
        animationSpec = springSpec,
        label = "favoriteStarRotation",
    )

    val color by animateColorAsState(
        targetValue = if (checked) LocalStatusColors.current.favorite else LocalStatusColors.current.scheduled,
        animationSpec = tween(motion.lineDirectionCrossfadeMs),
        label = "favoriteStarColor",
    )

    IconToggleButton(
        checked = checked,
        onCheckedChange = {
            hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
            onToggle()
        },
        interactionSource = interactionSource,
        modifier = modifier
            .size(DesignTokens.touchTargetMin)
            .graphicsLayer {
                val scale = popScale.value
                this.scaleX = scale
                this.scaleY = scale
                this.rotationZ = rotation
            }
            .pressScale(interactionSource),
    ) {
        Icon(
            imageVector = if (checked) Icons.Filled.Star else Icons.Outlined.StarOutline,
            contentDescription = description,
            tint = color,
        )
    }
}

/** Buscador pill tonal de 48 dp con anillo de foco animado y botón de borrado háptico. */
@Composable
fun SearchPill(
    query: String,
    onQueryChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    onFocusChanged: (Boolean) -> Unit = {},
) {
    val motion = rememberEffectiveMotionTokens()
    val haptic = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    val currentOnFocusChanged by rememberUpdatedState(onFocusChanged)
    DisposableEffect(focused) {
        currentOnFocusChanged(focused)
        onDispose { currentOnFocusChanged(false) }
    }
    val borderColor by animateColorAsState(
        targetValue = if (focused) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
        animationSpec = tween(motion.searchClearButtonMs),
        label = "searchFocusBorder",
    )

    TextField(
        value = query,
        onValueChange = onQueryChange,
        interactionSource = interactionSource,
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = DesignTokens.touchTargetMin)
            .border(1.dp, borderColor, CircleShape),
        placeholder = {
            Text(
                placeholder,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
        leadingIcon = {
            Icon(
                Icons.Filled.Search,
                contentDescription = null,
                tint = if (focused) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
        trailingIcon = {
            AnimatedVisibility(
                visible = query.isNotEmpty(),
                enter = fadeIn(tween(motion.searchClearButtonMs)) +
                    scaleIn(initialScale = motion.searchClearScaleFactor, animationSpec = tween(motion.searchClearButtonMs)),
                exit = fadeOut(tween(motion.searchClearButtonMs)) +
                    scaleOut(targetScale = motion.searchClearScaleFactor, animationSpec = tween(motion.searchClearButtonMs)),
                label = "searchClearButton",
            ) {
                IconButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onQueryChange("")
                    },
                ) {
                    Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.search_clear))
                }
            }
        },
        singleLine = true,
        shape = CircleShape,
        colors = TextFieldDefaults.colors(
            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
        ),
    )
}

/** Cabecera de 56 dp+: título (+ subtítulo) a la izquierda y acciones de 48 dp a la derecha. */
@Composable
fun ScreenHeader(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    titleModifier: Modifier = Modifier,
    titleMaxLines: Int = 1,
    applyStatusBarPadding: Boolean = true,
    navigation: (@Composable () -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = modifier
            .fillMaxWidth()
            .then(if (applyStatusBarPadding) Modifier.statusBarsPadding() else Modifier)
            .heightIn(min = DesignTokens.headerMinHeight)
            .padding(
                start = if (navigation == null) DesignTokens.spacingLg else DesignTokens.spacingXs,
                end = DesignTokens.spacingXs,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CompositionLocalProvider(LocalContentColor provides colors.onSurface) {
            navigation?.invoke()
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.headlineSmall,
                color = colors.onSurface,
                maxLines = titleMaxLines,
                overflow = TextOverflow.Ellipsis,
                modifier = titleModifier,
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        CompositionLocalProvider(LocalContentColor provides colors.onSurfaceVariant) { actions() }
    }
}

/** Tarjeta tonal elevada con contorno sutil y `pressScale` en interacciones. */
@Composable
fun BorderedCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    containerColor: Color = MaterialTheme.colorScheme.surface,
    shape: RoundedCornerShape = RoundedCornerShape(DesignTokens.cornerRadiusCard),
    content: @Composable () -> Unit,
) {
    val colors = CardDefaults.cardColors(containerColor = containerColor)
    val border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    if (onClick != null) {
        val interactionSource = remember { MutableInteractionSource() }
        Card(
            onClick = onClick,
            interactionSource = interactionSource,
            modifier = modifier
                .fillMaxWidth()
                .pressScale(interactionSource),
            shape = shape,
            colors = colors,
            border = border,
        ) {
            content()
        }
    } else {
        Card(
            modifier = modifier.fillMaxWidth(),
            shape = shape,
            colors = colors,
            border = border,
        ) {
            content()
        }
    }
}

/**
 * Tarjeta Hero con raíl lateral de color oficial Dbus (`4.dp`) y jerarquía tonal elevada.
 * Base visual del Signature Moment 1 (`NextAlertCard` y `NextBusHeroBoard`).
 */
@Composable
fun AccentRailCard(
    accentColor: Color,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val shape = RoundedCornerShape(DesignTokens.cornerRadiusHero)
    val interactionSource = remember { MutableInteractionSource() }
    val clickModifier = if (onClick != null) Modifier.pressScale(interactionSource) else Modifier
    val border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    val railWidth = DesignTokens.accentRailWidth

    val cardContent: @Composable () -> Unit = {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .drawBehind {
                    val railPx = railWidth.toPx()
                    val x = if (layoutDirection == LayoutDirection.Rtl) size.width - railPx else 0f
                    drawRect(
                        color = accentColor,
                        topLeft = Offset(x, 0f),
                        size = Size(railPx, size.height),
                    )
                }
                .padding(start = railWidth),
        ) {
            content()
        }
    }

    if (onClick != null) {
        Card(
            onClick = onClick,
            interactionSource = interactionSource,
            modifier = modifier.fillMaxWidth().then(clickModifier),
            shape = shape,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
            border = border,
        ) {
            cardContent()
        }
    } else {
        Card(
            modifier = modifier.fillMaxWidth(),
            shape = shape,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
            border = border,
        ) {
            cardContent()
        }
    }
}

/** `● 3 min` esmeralda en vivo, reloj en horario; píldora destacada si `≤ 2 min` en vivo. Nunca segundos. */
@Composable
fun MinutesLabel(
    minutes: Int,
    source: ArrivalSource,
    modifier: Modifier = Modifier,
    highlightImminent: Boolean = true,
) {
    val colors = LocalStatusColors.current
    val live = source == ArrivalSource.LIVE
    val imminent = highlightImminent && live && minutes <= 2
    val tint = if (live) colors.live else colors.scheduled
    val sourceText = stringResource(if (live) R.string.source_live else R.string.source_scheduled)
    val text = if (minutes <= 0) stringResource(R.string.minutes_now) else stringResource(R.string.minutes_short, minutes)
    val a11y = "$sourceText, $text"

    if (imminent) {
        Surface(
            color = colors.liveContainer,
            shape = RoundedCornerShape(DesignTokens.cornerRadiusPill),
            modifier = modifier.semantics(mergeDescendants = true) { contentDescription = a11y },
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(DesignTokens.spacingXxs),
                modifier = Modifier.padding(horizontal = DesignTokens.spacingSm, vertical = DesignTokens.spacingXs),
            ) {
                LiveSignalDot(isLive = true, liveColor = colors.onLiveContainer)
                TabularEtaCounter(
                    minutes = minutes,
                    style = CountdownRow,
                    color = colors.onLiveContainer,
                    format = { text },
                )
            }
        }
    } else {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(DesignTokens.spacingXxs),
            modifier = modifier.semantics(mergeDescendants = true) { contentDescription = a11y },
        ) {
            if (live) {
                LiveSignalDot(isLive = true, liveColor = tint)
            } else {
                Icon(
                    Icons.Outlined.Schedule,
                    contentDescription = null,
                    tint = tint,
                    modifier = Modifier.size(DesignTokens.iconSmall),
                )
            }
            TabularEtaCounter(minutes = minutes, format = { text }, style = CountdownRow, color = tint)
        }
    }
}

enum class SkeletonVariant { CARD, HERO, ARRIVAL_ROW }

/** Reserva la altura del contenido y muestra el badge, dos líneas de texto y la ETA. */
@Composable
fun SkeletonList(
    modifier: Modifier = Modifier,
    rows: Int = 4,
    rowHeight: Dp = DesignTokens.skeletonRowHeight,
    variant: SkeletonVariant = SkeletonVariant.CARD,
) {
    val description = stringResource(R.string.loading)
    val placeholder = MaterialTheme.colorScheme.surfaceContainerHigh
    val effectiveHeight = when (variant) {
        SkeletonVariant.HERO -> DesignTokens.heroSkeletonHeight
        SkeletonVariant.ARRIVAL_ROW -> DesignTokens.arrivalRowMinHeight
        SkeletonVariant.CARD -> rowHeight
    }
    val shapeRadius = when (variant) {
        SkeletonVariant.HERO -> DesignTokens.cornerRadiusHero
        else -> DesignTokens.cornerRadiusCard
    }
    val badgeSize = if (variant == SkeletonVariant.HERO) DesignTokens.lineBadgeLarge else DesignTokens.lineBadgeSize
    val etaHeight = if (variant == SkeletonVariant.HERO) DesignTokens.iconLarge else DesignTokens.iconMedium
    val shape = RoundedCornerShape(shapeRadius)
    val bar = RoundedCornerShape(DesignTokens.cornerRadiusPill)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(DesignTokens.spacingLg)
            .semantics { contentDescription = description },
        verticalArrangement = Arrangement.spacedBy(DesignTokens.spacingMd),
    ) {
        repeat(rows) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(effectiveHeight)
                    .background(MaterialTheme.colorScheme.surfaceContainerLow, shape)
                    .padding(horizontal = DesignTokens.spacingLg),
                horizontalArrangement = Arrangement.spacedBy(DesignTokens.spacingMd),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(badgeSize).background(placeholder, RoundedCornerShape(DesignTokens.cornerRadiusChip)))
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(DesignTokens.spacingXs),
                ) {
                    Box(Modifier.fillMaxWidth().height(DesignTokens.spacingMd).background(placeholder, bar))
                    Box(
                        Modifier.fillMaxWidth().padding(end = DesignTokens.spacingXl)
                            .height(DesignTokens.spacingSm).background(placeholder, bar),
                    )
                }
                Box(Modifier.size(width = DesignTokens.lineBadgeLarge, height = etaHeight).background(placeholder, bar))
            }
        }
    }
}

/** Etiqueta de sección en mayúsculas con seguimiento limpio, sin saltos de línea. */
@Composable
fun SectionLabel(
    text: String,
    modifier: Modifier = Modifier,
    trailing: String? = null,
    horizontalPadding: Dp = DesignTokens.spacingLg,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = horizontalPadding, vertical = DesignTokens.spacingSm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = text.uppercase(),
            style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 0.7.sp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (trailing != null) {
            Spacer(Modifier.width(DesignTokens.spacingSm))
            Text(
                text = trailing,
                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

/** Banner tonal no bloqueante (avisos de Dbus, datos viejos, canales bloqueados, sin ubicación). */
@Composable
fun InfoBanner(
    text: String,
    warning: Boolean,
    modifier: Modifier = Modifier,
    visible: Boolean = true,
    action: (@Composable () -> Unit)? = null,
) {
    val motion = rememberEffectiveMotionTokens()
    AnimatedVisibility(
        visible = visible,
        enter = expandVertically(animationSpec = tween(motion.infoBannerMs)) + fadeIn(tween(motion.infoBannerMs)),
        exit = shrinkVertically(animationSpec = tween(motion.infoBannerMs)) + fadeOut(tween(motion.infoBannerMs)),
        label = "infoBanner",
    ) {
        val colors = LocalStatusColors.current
        val bg = if (warning) colors.warningContainer else MaterialTheme.colorScheme.surfaceContainerHigh
        val fg = if (warning) colors.onWarningContainer else MaterialTheme.colorScheme.onSurfaceVariant
        Row(
            modifier = modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(DesignTokens.cornerRadiusBanner))
                .background(bg)
                .padding(horizontal = DesignTokens.spacingMd, vertical = DesignTokens.spacingSm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = if (warning) Icons.Outlined.WarningAmber else Icons.Outlined.Info,
                contentDescription = null,
                tint = fg,
                modifier = Modifier.size(DesignTokens.iconMedium),
            )
            Spacer(Modifier.width(DesignTokens.spacingSm))
            Text(
                text = text,
                style = MaterialTheme.typography.bodyMedium,
                color = fg,
                modifier = Modifier.weight(1f),
            )
            if (action != null) {
                Spacer(Modifier.width(DesignTokens.spacingXs))
                action()
            }
        }
    }
}

@Preview(showBackground = true)
@Preview(showBackground = true, uiMode = android.content.res.Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun CoreComponentsPreview() {
    BusDonostiaTheme {
        Column(
            modifier = Modifier
                .background(MaterialTheme.colorScheme.background)
                .padding(DesignTokens.spacingLg),
            verticalArrangement = Arrangement.spacedBy(DesignTokens.spacingMd),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(DesignTokens.spacingSm), verticalAlignment = Alignment.CenterVertically) {
                LineBadge("28", size = DesignTokens.lineBadgeLarge)
                LineBadge("B4")
                MinutesLabel(1, ArrivalSource.LIVE)
                MinutesLabel(9, ArrivalSource.SCHEDULED)
                FavoriteStar(checked = true, onToggle = {}, description = "")
            }
            InfoBanner(visible = true, text = "Desvío temporal en Boulevard", warning = true)
        }
    }
}
