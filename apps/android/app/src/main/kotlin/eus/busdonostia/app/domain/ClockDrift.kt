package eus.busdonostia.app.domain

import kotlin.math.abs

private const val MINUTES_PER_HOUR = 60
private const val MINUTES_PER_DAY = 24 * MINUTES_PER_HOUR
private const val MILLIS_PER_MINUTE = 60_000L
private const val MILLIS_PER_DAY = MINUTES_PER_DAY * MILLIS_PER_MINUTE

/** Deriva observada entre el reloj del móvil y las horas publicadas por Dbus. */
data class ClockDriftDiagnostic(
    val driftMinutes: Int,
    val thresholdMinutes: Int,
    val observedAtMs: Long,
)

/** Diferencia circular absoluta contra un epoch con el desplazamiento local aplicado. */
fun clockDriftMinutes(
    clockTime: String?,
    fetchedAtMs: Long,
    minutesAtFetch: Int,
    offsetAtMs: (Long) -> Long,
): Int? {
    val match = CLOCK_TIME_24H.matchEntire(clockTime?.trim() ?: return null) ?: return null
    val parsedMin = match.groupValues[1].toInt() * MINUTES_PER_HOUR + match.groupValues[2].toInt()
    val arrivalMs = fetchedAtMs + maxOf(0, minutesAtFetch) * MILLIS_PER_MINUTE
    val localMs = arrivalMs % MILLIS_PER_DAY + offsetAtMs(arrivalMs)
    val localDayMs = (localMs % MILLIS_PER_DAY + MILLIS_PER_DAY) % MILLIS_PER_DAY
    val expectedMin = (localDayMs / MILLIS_PER_MINUTE).toInt()
    val diff = abs(parsedMin - expectedMin)
    return minOf(diff, MINUTES_PER_DAY - diff)
}

/** Evalúa las horas de la respuesta válida más reciente que incluyó horas reconocibles. */
fun detectClockDrift(
    feeds: Iterable<StopFeed>,
    freshnessConfig: FreshnessConfig,
    offsetAtMs: (Long) -> Long,
): ClockDriftDiagnostic? {
    val latest = feeds.asSequence()
        .filter { feed ->
            feed.status != StopFeedStatus.API_ERROR &&
                feed.arrivals.any { it.clockTime?.trim()?.let(CLOCK_TIME_24H::matches) == true }
        }
        .maxByOrNull { it.fetchedAtMs }
        ?: return null
    val drift = latest.arrivals.mapNotNull { arrival ->
        clockDriftMinutes(arrival.clockTime, arrival.fetchedAtMs, arrival.minutesAtFetch, offsetAtMs)
    }.minOrNull() ?: return null
    val threshold = maxOf(0, freshnessConfig.clockDriftMaxMinutes)
    return if (drift > threshold) ClockDriftDiagnostic(drift, threshold, latest.fetchedAtMs) else null
}
