package eus.busdonostia.app.ui.seasonal

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AcUnit
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import eus.busdonostia.app.data.inapp.DonostiaCalendar
import eus.busdonostia.app.domain.SeasonalConfig
import eus.busdonostia.app.domain.seasonal.SeasonalPlaybackTracker
import eus.busdonostia.app.domain.seasonal.resolveSeasonal
import eus.busdonostia.app.ui.components.LocalReducedMotion
import eus.busdonostia.app.ui.components.rememberEffectiveMotionTokens
import eus.busdonostia.app.ui.theme.DesignTokens
import eus.busdonostia.app.ui.theme.MotionTokens
import kotlinx.coroutines.delay

private data class SnowflakeSpec(
    val xFraction: Float,
    val startYFraction: Float,
    val driftFraction: Float,
    val radiusFactor: Float,
)

private val SNOWFLAKE_SPECS = listOf(
    SnowflakeSpec(xFraction = 0.14f, startYFraction = 0.12f, driftFraction = 0.03f, radiusFactor = 0.4f),
    SnowflakeSpec(xFraction = 0.28f, startYFraction = 0.05f, driftFraction = -0.02f, radiusFactor = 0.35f),
    SnowflakeSpec(xFraction = 0.44f, startYFraction = 0.18f, driftFraction = 0.02f, radiusFactor = 0.45f),
    SnowflakeSpec(xFraction = 0.58f, startYFraction = 0.08f, driftFraction = -0.03f, radiusFactor = 0.3f),
    SnowflakeSpec(xFraction = 0.72f, startYFraction = 0.16f, driftFraction = 0.02f, radiusFactor = 0.4f),
    SnowflakeSpec(xFraction = 0.84f, startYFraction = 0.06f, driftFraction = -0.02f, radiusFactor = 0.35f),
)

/**
 * Hoja decorativa aislada para la cabecera de Inicio.
 * - Dibuja en `drawBehind` leyendo el progreso animado únicamente en fase de dibujo.
 * - Respeta `LocalReducedMotion` y `LocalInspectionMode` mostrando icono estático sin animación.
 * - Se cancela de inmediato al salir de Inicio, pasar a background o abrir cualquier bloqueador.
 */
@Composable
fun SeasonalHeaderEffect(
    config: SeasonalConfig,
    sessionId: Long,
    suppressed: Boolean,
    playbackTracker: SeasonalPlaybackTracker,
    modifier: Modifier = Modifier,
    nowMs: () -> Long = System::currentTimeMillis,
    windowResolver: (String, String, String) -> Pair<Long, Long>? = DonostiaCalendar::dateRangeToEpochWindow,
    waitForBoundary: suspend (Long) -> Unit = { delay(it) },
) {
    val currentNowMs by rememberUpdatedState(nowMs)
    val lifecycleOwner = LocalLifecycleOwner.current
    var isResumed by remember(lifecycleOwner) {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
    }
    var recalcEpoch by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(config, lifecycleOwner) {
        isResumed = true
        recalcEpoch++
        onPauseOrDispose { isResumed = false }
    }

    var resolution by remember(config) {
        mutableStateOf(resolveSeasonal(config, currentNowMs(), windowResolver))
    }
    LaunchedEffect(config, recalcEpoch) {
        resolution = resolveSeasonal(config, currentNowMs(), windowResolver)
    }

    LaunchedEffect(config, isResumed, suppressed, resolution.nextBoundaryMs) {
        if (!isResumed || suppressed) return@LaunchedEffect
        val boundary = resolution.nextBoundaryMs ?: return@LaunchedEffect
        val waitMs = (boundary - currentNowMs()).coerceAtLeast(0L)
        waitForBoundary(waitMs)
        recalcEpoch++
    }

    val reducedMotion = LocalReducedMotion.current
    val inspectionMode = LocalInspectionMode.current
    val motion = rememberEffectiveMotionTokens()
    val activeEffectId = resolution.activeEffectId
    val activeWindowKey = resolution.windowKey?.takeIf { activeEffectId != null && isResumed && !suppressed }
    val isEligible = activeWindowKey != null
    val showStaticIcon = isEligible && (reducedMotion || inspectionMode)

    val burstProgress = remember { Animatable(0f) }
    var burstRunning by remember { mutableStateOf(false) }

    LaunchedEffect(activeWindowKey, sessionId, reducedMotion, inspectionMode, motion.particlesDurationMs) {
        if (activeWindowKey == null || reducedMotion || inspectionMode || motion.particlesDurationMs <= 0) {
            burstRunning = false
            burstProgress.snapTo(0f)
            return@LaunchedEffect
        }
        if (!playbackTracker.tryClaimBurst(sessionId, activeWindowKey)) {
            burstRunning = false
            burstProgress.snapTo(0f)
            return@LaunchedEffect
        }
        burstRunning = true
        try {
            burstProgress.snapTo(0f)
            burstProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(
                    durationMillis = motion.particlesDurationMs,
                    easing = LinearEasing,
                ),
            )
        } finally {
            burstRunning = false
            burstProgress.snapTo(0f)
        }
    }

    if (!isEligible) return

    val particleColor = MaterialTheme.colorScheme.primary
    val baseRadiusDp = DesignTokens.timelineIntermediateNode

    Box(
        modifier = modifier
            .clearAndSetSemantics {}
            .drawBehind {
                if (!burstRunning) return@drawBehind
                val progress = burstProgress.value
                val envelope = if (progress < 0.5f) progress * 2f else (1f - progress) * 2f
                val particleAlpha = (envelope * MotionTokens.LivePulse.RADAR_MAX_ALPHA).coerceIn(0f, 1f)
                if (particleAlpha <= 0f) return@drawBehind
                val baseRadiusPx = baseRadiusDp.toPx()
                val travelY = size.height * 0.7f
                SNOWFLAKE_SPECS.forEach { flake ->
                    val cx = size.width * (flake.xFraction + flake.driftFraction * progress)
                    val cy = size.height * flake.startYFraction + travelY * progress
                    drawCircle(
                        color = particleColor.copy(alpha = particleAlpha),
                        radius = baseRadiusPx * flake.radiusFactor,
                        center = Offset(cx, cy),
                    )
                }
            },
    ) {
        if (showStaticIcon) {
            Icon(
                imageVector = Icons.Outlined.AcUnit,
                contentDescription = null,
                tint = particleColor,
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = DesignTokens.touchTargetMin + DesignTokens.spacingLg)
                    .size(DesignTokens.iconSmall)
                    .testTag("seasonal-static-icon"),
            )
        }
    }
}
