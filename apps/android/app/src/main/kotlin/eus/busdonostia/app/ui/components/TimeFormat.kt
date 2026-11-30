package eus.busdonostia.app.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import eus.busdonostia.app.R
import eus.busdonostia.app.domain.CLOCK_TIME_24H
import eus.busdonostia.app.domain.FreshnessConfig
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.abs

private val HH_MM: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
private val DEFAULT_FRESHNESS = FreshnessConfig()
private const val MINUTES_PER_HOUR = 60
private const val MINUTES_PER_DAY = 24 * MINUTES_PER_HOUR
private const val MILLIS_PER_MINUTE = 60_000L

/** Zona horaria por defecto para las horas `HH:mm` publicadas por Dbus. */
val DBUS_CLOCK_ZONE: ZoneId = ZoneId.of(DEFAULT_FRESHNESS.clockTimeZoneId)

/** Resuelve un ID IANA de zona horaria con fallback seguro a [DBUS_CLOCK_ZONE]. */
fun resolveClockZone(zoneId: String): ZoneId =
    runCatching { ZoneId.of(zoneId) }.getOrDefault(DBUS_CLOCK_ZONE)

/** Formatea un epoch en milisegundos como `HH:mm` en la zona horaria del dispositivo. */
fun clockOf(ms: Long): String = HH_MM.format(Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()))

data class ArrivalDurationParts(val hours: Int, val minutes: Int)

/** Descompone minutos totales de llegada en horas y minutos restantes (coercido a `>= 0`). */
fun splitArrivalMinutes(totalMinutes: Int): ArrivalDurationParts {
    val clamped = maxOf(0, totalMinutes)
    return ArrivalDurationParts(
        hours = clamped / MINUTES_PER_HOUR,
        minutes = clamped % MINUTES_PER_HOUR,
    )
}

/** Formatea una espera en minutos usando `Ahora`, `X min`, `X h` o `X h Y min`. */
@Composable
fun arrivalMinutesText(minutes: Int): String {
    if (minutes <= 0) return stringResource(R.string.minutes_now)
    if (minutes < MINUTES_PER_HOUR) return stringResource(R.string.minutes_short, minutes)
    val parts = splitArrivalMinutes(minutes)
    return if (parts.minutes == 0) {
        stringResource(R.string.hours_short, parts.hours)
    } else {
        stringResource(R.string.hours_minutes_short, parts.hours, parts.minutes)
    }
}

/**
 * Valida que [clockTime] sea un `HH:mm` estricto de 24 h y coherente con
 * `fetchedAtMs + minutesAtFetch` dentro de [maxDriftMinutes] (con cruce de medianoche).
 */
fun validatedClockTime(
    clockTime: String?,
    fetchedAtMs: Long,
    minutesAtFetch: Int,
    zone: ZoneId = DBUS_CLOCK_ZONE,
    maxDriftMinutes: Int = DEFAULT_FRESHNESS.clockDriftMaxMinutes,
): String? {
    val normalized = clockTime?.trim() ?: return null
    val match = CLOCK_TIME_24H.matchEntire(normalized) ?: return null
    val parsedHour = match.groupValues[1].toInt()
    val parsedMinute = match.groupValues[2].toInt()
    val parsedMin = parsedHour * MINUTES_PER_HOUR + parsedMinute

    val expectedTime = Instant.ofEpochMilli(fetchedAtMs + maxOf(0, minutesAtFetch) * MILLIS_PER_MINUTE)
        .atZone(zone)
        .toLocalTime()
    val expectedMin = expectedTime.hour * MINUTES_PER_HOUR + expectedTime.minute

    val diff = abs(parsedMin - expectedMin)
    val circularDiff = minOf(diff, MINUTES_PER_DAY - diff)
    return if (circularDiff <= maxOf(0, maxDriftMinutes)) normalized else null
}
