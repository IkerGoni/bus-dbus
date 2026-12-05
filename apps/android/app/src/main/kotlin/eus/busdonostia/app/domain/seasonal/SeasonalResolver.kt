package eus.busdonostia.app.domain.seasonal

import eus.busdonostia.app.domain.SeasonalConfig
import kotlinx.coroutines.flow.MutableStateFlow

/** Resultado de evaluar la ventana estacional `[start, end)` para el reloj actual. */
data class SeasonalResolution(
    val activeEffectId: String?,
    val windowKey: String?,
    val nextBoundaryMs: Long?,
)

/**
 * Evalúa si la configuración estacional está activa en [nowMs] para la ventana `[startDate, endDate)`
 * resuelta por [windowResolver] en su zona horaria.
 */
fun resolveSeasonal(
    config: SeasonalConfig,
    nowMs: Long,
    windowResolver: (startDate: String, endDate: String, timeZoneId: String) -> Pair<Long, Long>?,
): SeasonalResolution {
    if (!config.enabled) return SeasonalResolution(activeEffectId = null, windowKey = null, nextBoundaryMs = null)
    val (startMs, endMs) = windowResolver(config.startDate, config.endDate, config.timeZoneId)
        ?: return SeasonalResolution(activeEffectId = null, windowKey = null, nextBoundaryMs = null)
    val windowKey = "${config.effectId}:${config.startDate}:${config.endDate}:${config.timeZoneId}"
    return when {
        nowMs < startMs -> SeasonalResolution(
            activeEffectId = null,
            windowKey = windowKey,
            nextBoundaryMs = startMs,
        )
        nowMs < endMs -> SeasonalResolution(
            activeEffectId = config.effectId,
            windowKey = windowKey,
            nextBoundaryMs = endMs,
        )
        else -> SeasonalResolution(
            activeEffectId = null,
            windowKey = null,
            nextBoundaryMs = null,
        )
    }
}

private data class SessionClaimState(
    val sessionId: Long,
    val claimedWindowKeys: Set<String>,
)

/**
 * Limita la ráfaga estacional a un máximo de 1 reproducción por ventana dentro de la sesión real
 * de primer plano, recordando todas las ventanas ya reclamadas en dicha sesión aunque alternen.
 */
class SeasonalPlaybackTracker {
    private val claimedBySession = MutableStateFlow<SessionClaimState?>(null)

    fun tryClaimBurst(sessionId: Long, windowKey: String): Boolean {
        while (true) {
            val current = claimedBySession.value
            val next = when {
                current == null || current.sessionId != sessionId -> SessionClaimState(
                    sessionId = sessionId,
                    claimedWindowKeys = setOf(windowKey),
                )
                windowKey in current.claimedWindowKeys -> return false
                else -> current.copy(claimedWindowKeys = current.claimedWindowKeys + windowKey)
            }
            if (claimedBySession.compareAndSet(current, next)) return true
        }
    }
}
