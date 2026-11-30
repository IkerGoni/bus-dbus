package eus.busdonostia.app.ui.components

import android.provider.Settings
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import eus.busdonostia.app.ui.theme.DesignTokens
import eus.busdonostia.app.ui.theme.MotionTokens

/** CompositionLocal para accesibilidad: true cuando el usuario tiene "Quitar animaciones" activado. */
val LocalReducedMotion = compositionLocalOf { false }

/**
 * Contrato de insets raíz provisto por `AppShell` (API 26–36, un solo consumidor por eje/zona).
 *
 * - **Horizontal** (`horizontalConsumedByShell = true`): consumido una vez por `AppShell`
 *   (`windowInsetsPadding`). Las pantallas dentro de `AppShell` no deben reaplicar insets
 *   horizontales de barras del sistema ni cutouts laterales.
 * - **Superior**: no consumido por `AppShell` (permite fondos/lavados edge-to-edge bajo la barra
 *   de estado). Consumido una sola vez por `ScreenHeader` (`topSystemChromeInsets()`);
 *   `StatusBarScrim` solo dibuja protección visual.
 * - **Inferior**: no consumido por `AppShell` sobre el contenido para permitir scroll bajo el dock
 *   y la barra de navegación. Las pantallas hoja leen [bottomBar], [bottomDock], [bottomContent] o
 *   [bottomContentWithIme] según tengan dock, CTA fijo o entrada con teclado.
 */
@Immutable
data class RootInsets(
    val topBar: Dp = 0.dp,
    val bottomBar: Dp = 0.dp,
    val bottomDock: Dp = 0.dp,
    val imeBottom: Dp = 0.dp,
    val dockVisible: Boolean = false,
    val horizontalConsumedByShell: Boolean = false,
) {
    /** Despeje inferior mínimo para contenido desplazable o estados vacíos (sin IME). */
    val bottomContent: Dp
        get() = if (dockVisible) bottomDock else bottomBar

    /** Despeje inferior combinando cromo/dock y teclado sin doble suma. */
    val bottomContentWithIme: Dp
        get() = maxOf(bottomContent, imeBottom)
}

/** Contrato raíz de insets provisto por `AppShell` para las pantallas hoja. */
val LocalRootInsets = compositionLocalOf { RootInsets() }

/**
 * Espacio inferior reservado para el Floating Pill Dock en pestañas raíz (`0.dp` en detalles).
 *
 * Se mantiene con semántica previa intacta (sin descontar IME) para no romper consumidores hoja
 * que no aplican `imePadding()` antes de migrar en Ola 2. Los casos con teclado (búsqueda inicial
 * con foco y sin consulta, resultados con teclado, `SnackbarHost` sobre dock/IME y botón fijo
 * «Guardar») se resuelven al migrar cada pantalla hoja a [LocalRootInsets] / [bottomChromeOrImeInsets].
 */
val LocalBottomDockInset = compositionLocalOf { 0.dp }

/** Cromo superior del sistema (barra de estado + cutout superior + caption bar, sin IME). */
@Composable
fun topSystemChromeInsets(): WindowInsets =
    WindowInsets.systemBars.union(WindowInsets.displayCutout).only(WindowInsetsSides.Top)

/** Cromo horizontal del sistema (barra lateral en apaisado + cutouts laterales, sin IME). */
@Composable
fun horizontalSystemChromeInsets(): WindowInsets =
    WindowInsets.systemBars.union(WindowInsets.displayCutout).only(WindowInsetsSides.Horizontal)

/** Cromo inferior permanente del sistema (barra de navegación + cutout inferior, sin IME). */
@Composable
fun bottomSystemChromeInsets(): WindowInsets =
    WindowInsets.navigationBars.union(WindowInsets.displayCutout).only(WindowInsetsSides.Bottom)

/** Cromo inferior combinado con teclado (un único consumidor inferior para CTAs fijos con IME). */
@Composable
fun bottomChromeOrImeInsets(): WindowInsets =
    bottomSystemChromeInsets().union(WindowInsets.ime).only(WindowInsetsSides.Bottom)

internal fun resolveRootInsets(
    topBarInset: Dp,
    bottomBarInset: Dp,
    imeBottomInset: Dp,
    routeShowsDock: Boolean,
    dockClearance: Dp,
): RootInsets {
    val safeTop = topBarInset.coerceAtLeast(0.dp)
    val safeBottomBar = bottomBarInset.coerceAtLeast(0.dp)
    val safeIme = imeBottomInset.coerceAtLeast(0.dp)
    val dockVisible = routeShowsDock && safeIme == 0.dp
    val bottomDock = if (dockVisible) dockClearance.coerceAtLeast(0.dp) + safeBottomBar else 0.dp
    return RootInsets(
        topBar = safeTop,
        bottomBar = safeBottomBar,
        bottomDock = bottomDock,
        imeBottom = safeIme,
        dockVisible = dockVisible,
        horizontalConsumedByShell = true,
    )
}

/**
 * Valor compatible para [LocalBottomDockInset] durante la transición Ola 1 → Ola 2.
 * Conserva la reserva previa `dockClearance + bottomBar` en pestañas (y `0.dp` en detalles)
 * sin descontar IME, para no alterar consumidores hoja que no aplican `imePadding()`.
 */
internal fun compatibleBottomDockInset(
    routeShowsDock: Boolean,
    bottomBarInset: Dp,
    dockClearance: Dp,
): Dp {
    if (!routeShowsDock) return 0.dp
    return dockClearance.coerceAtLeast(0.dp) + bottomBarInset.coerceAtLeast(0.dp)
}

@OptIn(ExperimentalSharedTransitionApi::class)
val LocalSharedTransitionScope = compositionLocalOf<SharedTransitionScope?> { null }

val LocalAnimatedVisibilityScope = compositionLocalOf<AnimatedVisibilityScope?> { null }

@OptIn(ExperimentalSharedTransitionApi::class)
fun Modifier.optionalSharedElement(key: String): Modifier = composed {
    if (LocalReducedMotion.current) return@composed this
    val sharedScope = LocalSharedTransitionScope.current ?: return@composed this
    val visScope = LocalAnimatedVisibilityScope.current ?: return@composed this
    with(sharedScope) {
        this@composed.sharedElement(
            sharedContentState = rememberSharedContentState(key = key),
            animatedVisibilityScope = visScope,
        )
    }
}

@Composable
fun AnimatedMinutesText(
    minutes: Int,
    formattedText: String,
    modifier: Modifier = Modifier,
    style: TextStyle = LocalTextStyle.current,
    color: Color = Color.Unspecified,
    maxLines: Int = 1,
    softWrap: Boolean = false,
    overflow: TextOverflow = TextOverflow.Clip,
) {
    val reducedMotion = LocalReducedMotion.current
    val motion = rememberEffectiveMotionTokens()
    val tabularStyle = style.copy(fontFeatureSettings = "tnum")

    if (reducedMotion) {
        Text(
            text = formattedText,
            style = tabularStyle,
            color = color,
            modifier = modifier,
            maxLines = maxLines,
            softWrap = softWrap,
            overflow = overflow,
        )
    } else {
        AnimatedContent(
            targetState = minutes to formattedText,
            transitionSpec = {
                val isDecreasing = targetState.first < initialState.first
                val enterOffset: (Int) -> Int = { height -> if (isDecreasing) -height else height }
                val exitOffset: (Int) -> Int = { height -> if (isDecreasing) height else -height }

                (
                    slideInVertically(
                        animationSpec = tween(
                            durationMillis = motion.minutesSlideInMs,
                            easing = FastOutSlowInEasing,
                        ),
                        initialOffsetY = enterOffset,
                    ) + fadeIn(
                        animationSpec = tween(durationMillis = motion.minutesSlideInMs),
                    )
                    ).togetherWith(
                    slideOutVertically(
                        animationSpec = tween(
                            durationMillis = motion.minutesSlideOutMs,
                            easing = FastOutSlowInEasing,
                        ),
                        targetOffsetY = exitOffset,
                    ) + fadeOut(
                        animationSpec = tween(durationMillis = motion.minutesSlideOutMs),
                    ),
                )
            },
            label = "minutesSlide",
            modifier = modifier,
        ) { (_, text) ->
            Text(
                text = text,
                style = tabularStyle,
                color = color,
                maxLines = maxLines,
                softWrap = softWrap,
                overflow = overflow,
            )
        }
    }
}

/**
 * Lee `Settings.Global.ANIMATOR_DURATION_SCALE == 0f` (API real de Android para "Quitar animaciones").
 * En `@Preview` / Robolectric (`LocalInspectionMode.current`) devuelve `true` para no bloquear `waitForIdle()`.
 */
@Composable
fun rememberSystemReducedMotion(): Boolean {
    if (LocalInspectionMode.current) return true
    val context = LocalContext.current
    return remember(context) {
        Settings.Global.getFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1f,
        ) == 0f
    }
}

/**
 * Devuelve los tokens de motion resueltos según accesibilidad.
 * Cuando `reducedMotion == true`, colapsa todas las duraciones a 0 y desactiva pulsos/rotaciones.
 */
@Composable
fun rememberEffectiveMotionTokens(): MotionTokens.ResolvedMotionTokens {
    val reducedMotion = LocalReducedMotion.current
    return MotionTokens.resolve(reducedMotion)
}

/** Spring de tokens; en reduced motion devuelve snap() (instantáneo). */
@Composable
fun <T> rememberMotionSpring(bouncy: Boolean = false): FiniteAnimationSpec<T> {
    val reduced = LocalReducedMotion.current
    val m = rememberEffectiveMotionTokens()
    return remember(reduced, bouncy) {
        if (reduced) {
            snap()
        } else {
            spring(
                dampingRatio = if (bouncy) m.springMediumBounceDamping else m.springNoBounceDamping,
                stiffness = m.springMediumStiffness,
            )
        }
    }
}

/** animateItem con tokens; en reduced motion, sin animación (specs = null). */
@Composable
fun LazyItemScope.motionAnimateItem(modifier: Modifier = Modifier): Modifier {
    val reduced = LocalReducedMotion.current
    val m = rememberEffectiveMotionTokens()
    return if (reduced) {
        modifier.animateItem(fadeInSpec = null, placementSpec = null, fadeOutSpec = null)
    } else {
        modifier.animateItem(
            fadeInSpec = tween(m.arrivalsStateFadeInMs),
            placementSpec = spring(m.springNoBounceDamping, m.springMediumStiffness),
            fadeOutSpec = tween(m.arrivalsStateFadeOutMs),
        )
    }
}

/**
 * Modifier de escala al pulsar (press feedback) operando EXCLUSIVAMENTE en `graphicsLayer`.
 * No dispara recomposición ni cambios de layout. Respeta `LocalReducedMotion`.
 */
fun Modifier.pressScale(
    interactionSource: MutableInteractionSource,
    enabled: Boolean = true,
): Modifier = composed {
    val reducedMotion = LocalReducedMotion.current
    val isPressed by interactionSource.collectIsPressedAsState()
    val motion = rememberEffectiveMotionTokens()
    val springSpec = rememberMotionSpring<Float>()
    val scale by animateFloatAsState(
        targetValue = if (enabled && isPressed && !reducedMotion) motion.pressScaleFactor else 1f,
        animationSpec = springSpec,
        label = "pressScale",
    )
    graphicsLayer {
        this.scaleX = scale
        this.scaleY = scale
    }
}

/**
 * Punto de pulso LIVE (GPS) — 8 dp, alpha animado `1.0 ↔ 0.3` en 1100 ms.
 * El texto de minutos permanece al 100% opacidad con `tnum`; solo pulsa el punto.
 * Respeta `LocalReducedMotion` y `LocalInspectionMode` (no bloquea tests).
 */
@Composable
fun LiveSignalDot(
    isLive: Boolean,
    modifier: Modifier = Modifier,
    dotSize: Dp = DesignTokens.liveSignalDotSize,
    liveColor: Color = MaterialTheme.colorScheme.primary,
    scheduledColor: Color = MaterialTheme.colorScheme.outline,
) {
    val reducedMotion = LocalReducedMotion.current
    val motion = rememberEffectiveMotionTokens()
    val animatePulse = isLive && !reducedMotion && !LocalInspectionMode.current
    val alpha = if (animatePulse) {
        val transition = rememberInfiniteTransition(label = "liveGpsPulse")
        transition.animateFloat(
            initialValue = motion.livePulseMaxAlpha,
            targetValue = motion.livePulseMinAlpha,
            animationSpec = infiniteRepeatable(
                animation = tween(
                    durationMillis = motion.livePulseDurationMs,
                    easing = FastOutSlowInEasing,
                ),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "liveDotAlpha",
        )
    } else {
        remember { mutableFloatStateOf(1f) }
    }

    Box(
        modifier = modifier
            .size(dotSize)
            .graphicsLayer { this.alpha = alpha.value }
            .background(
                color = if (isLive) liveColor else scheduledColor,
                shape = CircleShape,
            ),
    )
}

/**
 * Baliza radar concéntrica para Hero Boards (`NextAlertCard`, `NextBusHeroBoard`).
 * Dibuja un núcleo sólido + halo expansivo sutil en fase de dibujo (`graphicsLayer`).
 * Desactivada bajo `LocalReducedMotion` y `LocalInspectionMode`.
 */
@Composable
fun LiveRadarBeacon(
    isLive: Boolean,
    liveColor: Color,
    scheduledColor: Color,
    modifier: Modifier = Modifier,
    coreSize: Dp = DesignTokens.liveSignalDotSize,
) {
    val reducedMotion = LocalReducedMotion.current
    val motion = rememberEffectiveMotionTokens()
    val animatePulse = isLive && !reducedMotion && !LocalInspectionMode.current

    val pulseProgress = if (animatePulse) {
        val transition = rememberInfiniteTransition(label = "liveRadarBeacon")
        transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(
                    durationMillis = motion.livePulseDurationMs,
                    easing = LinearEasing,
                ),
                repeatMode = RepeatMode.Restart,
            ),
            label = "radarProgress",
        )
    } else {
        remember { mutableFloatStateOf(0f) }
    }

    Box(
        modifier = modifier.size(DesignTokens.iconMedium),
        contentAlignment = Alignment.Center,
    ) {
        if (animatePulse) {
            Box(
                modifier = Modifier
                    .size(DesignTokens.iconMedium)
                    .graphicsLayer {
                        val p = pulseProgress.value
                        val scale = motion.livePulseRadarMinScale +
                            ((motion.livePulseRadarMaxScale - motion.livePulseRadarMinScale) * p)
                        scaleX = scale
                        scaleY = scale
                        alpha = (1f - p) * motion.livePulseRadarMaxAlpha
                    }
                    .background(liveColor, CircleShape),
            )
        }
        Box(
            modifier = Modifier
                .size(coreSize)
                .background(if (isLive) liveColor else scheduledColor, CircleShape),
        )
    }
}

/** Protección sutil superior para garantizar legibilidad de iconos de estado al hacer scroll. */
@Composable
fun StatusBarScrim(
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.background,
    topInsets: WindowInsets = topSystemChromeInsets(),
) {
    val density = LocalDensity.current
    val topPx = topInsets.getTop(density)
    if (topPx <= 0) return
    val heightDp = with(density) { (topPx * MotionTokens.StatusBarScrim.HEIGHT_MULTIPLIER).toDp() }
    Spacer(
        modifier = modifier
            .fillMaxWidth()
            .height(heightDp)
            .drawWithCache {
                val brush = Brush.verticalGradient(
                    colors = listOf(
                        color.copy(alpha = MotionTokens.StatusBarScrim.TOP_ALPHA),
                        color.copy(alpha = MotionTokens.StatusBarScrim.MID_ALPHA),
                        Color.Transparent,
                    ),
                )
                onDrawBehind {
                    drawRect(brush = brush)
                }
            },
    )
}
