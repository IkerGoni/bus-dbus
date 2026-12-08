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
import kotlinx.coroutines.delay

private const val MAX_X_SLOT = 5
private const val MAX_Y_BAND = 4
private const val MAX_RADIUS_BAND = 3

private data class SnowflakeLane(
    val xSlot: Int,
    val yBand: Int,
    val radiusBand: Int,
    val primaryDrift: Boolean,
    val driftSign: Int,
)

private val SNOWFLAKE_LANES = listOf(
    SnowflakeLane(xSlot = 0, yBand = 2, radiusBand = 2, primaryDrift = true, driftSign = 1),
    SnowflakeLane(xSlot = 1, yBand = 0, radiusBand = 1, primaryDrift = false, driftSign = -1),
    SnowflakeLane(xSlot = 2, yBand = 4, radiusBand = 3, primaryDrift = false, driftSign = 1),
    SnowflakeLane(xSlot = 3, yBand = 1, radiusBand = 0, primaryDrift = true, driftSign = -1),
    SnowflakeLane(xSlot = 4, yBand = 3, radiusBand = 2, primaryDrift = false, driftSign = 1),
    SnowflakeLane(xSlot = 5, yBand = 0, radiusBand = 1, primaryDrift = false, driftSign = -1),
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

    LaunchedEffect(activeWindowKey, sessionId, reducedMotion, inspectionMode, motion.seasonalBurstDurationMs) {
        if (activeWindowKey == null || reducedMotion || inspectionMode || motion.seasonalBurstDurationMs <= 0) {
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
                    durationMillis = motion.seasonalBurstDurationMs,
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
                val midpoint = motion.seasonalEnvelopeMidpointFraction
                val envelope = when {
                    midpoint <= 0f || midpoint >= 1f -> 0f
                    progress < midpoint -> progress / midpoint
                    else -> (1f - progress) / (1f - midpoint)
                }
                val particleAlpha = (envelope * motion.seasonalParticleMaxAlpha).coerceIn(0f, 1f)
                if (particleAlpha <= 0f) return@drawBehind
                val baseRadiusPx = baseRadiusDp.toPx()
                val travelY = size.height * motion.seasonalVerticalTravelFraction
                val xSpan = (1f - motion.seasonalHorizontalInsetFraction - motion.seasonalHorizontalInsetFraction)
                    .coerceAtLeast(0f)
                val radiusSpan = (motion.seasonalParticleMaxRadiusScale - motion.seasonalParticleMinRadiusScale)
                    .coerceAtLeast(0f)
                SNOWFLAKE_LANES.forEach { lane ->
                    val xFraction = motion.seasonalHorizontalInsetFraction +
                        xSpan * (lane.xSlot.toFloat() / MAX_X_SLOT.toFloat())
                    val startYFraction = motion.seasonalStartYMinFraction +
                        motion.seasonalStartYSpreadFraction * (lane.yBand.toFloat() / MAX_Y_BAND.toFloat())
                    val driftMagnitude = if (lane.primaryDrift) {
                        motion.seasonalDriftPrimaryFraction
                    } else {
                        motion.seasonalDriftSecondaryFraction
                    }
                    val driftFraction = driftMagnitude * lane.driftSign.toFloat()
                    val radiusFactor = motion.seasonalParticleMinRadiusScale +
                        radiusSpan * (lane.radiusBand.toFloat() / MAX_RADIUS_BAND.toFloat())
                    val cx = size.width * (xFraction + driftFraction * progress)
                    val cy = size.height * startYFraction + travelY * progress
                    drawCircle(
                        color = particleColor.copy(alpha = particleAlpha),
                        radius = baseRadiusPx * radiusFactor,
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
