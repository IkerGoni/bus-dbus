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

/**
 * Limita la ráfaga estacional a un máximo de 1 reproducción por ventana y sesión real
 * de primer plano, conservando el marcador en proceso ante recreación o dispose de Inicio.
 */
class SeasonalPlaybackTracker {
    private val lastClaimed = MutableStateFlow<Pair<Long, String>?>(null)

    fun tryClaimBurst(sessionId: Long, windowKey: String): Boolean {
        val target = sessionId to windowKey
        while (true) {
            val current = lastClaimed.value
            if (current == target) return false
            if (lastClaimed.compareAndSet(current, target)) return true
        }
    }
}
