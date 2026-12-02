package eus.busdonostia.app.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import eus.busdonostia.app.R
import eus.busdonostia.app.data.system.DBUS_CLOCK_ZONE
import eus.busdonostia.app.data.system.offsetAtMs
import eus.busdonostia.app.data.system.resolveClockZone
import eus.busdonostia.app.domain.clockDriftMinutes
import eus.busdonostia.app.domain.Arrival
import eus.busdonostia.app.domain.FreshnessConfig
import eus.busdonostia.app.domain.estimatedArrivalAtMs
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

private val HH_MM: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
private val DEFAULT_FRESHNESS = FreshnessConfig()
private const val MINUTES_PER_HOUR = 60

/** Formatea un epoch en milisegundos como `HH:mm` (24 h) en la zona horaria indicada. */
fun clockOf(ms: Long, zone: ZoneId = ZoneId.systemDefault()): String =
    HH_MM.format(Instant.ofEpochMilli(ms).atZone(zone))

/** Formatea una fecha en formato medio localizado (p. ej. «22 nov 2026»). */
fun formatMediumDate(
    ms: Long,
    locale: Locale,
    zone: ZoneId = ZoneId.systemDefault(),
): String = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
    .withLocale(locale)
    .format(Instant.ofEpochMilli(ms).atZone(zone))

/** Formatea fecha media + hora 24 h (`HH:mm`), sin formato AM/PM en ningún idioma (P2-1). */
fun formatMediumDateTime24h(
    ms: Long,
    locale: Locale,
    zone: ZoneId = ZoneId.systemDefault(),
): String = "${formatMediumDate(ms, locale, zone)} · ${clockOf(ms, zone)}"

/** Formatea la fecha ISO-8601 del catálogo en formato medio localizado; null si no es parseable. */
fun formatCatalogDate(
    isoInstant: String,
    locale: Locale,
    zone: ZoneId = ZoneId.systemDefault(),
): String? = runCatching {
    formatMediumDate(Instant.parse(isoInstant).toEpochMilli(), locale, zone)
}.getOrNull()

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
    val drift = clockDriftMinutes(normalized, fetchedAtMs, minutesAtFetch, zone::offsetAtMs) ?: return null
    return if (drift <= maxOf(0, maxDriftMinutes)) normalized else null
}

/**
 * Hora `HH:mm` para mostrar una llegada (P2-1):
 * - La hora base se calcula siempre desde `fetchedAtMs + minutesAtFetch` del reloj del móvil.
 * - La hora de Dbus solo se usa si pasa [validatedClockTime] dentro de `clockDriftMaxMinutes`
 *   y la zona mostrada comparte desplazamiento con `clockTimeZoneId`.
 */
fun displayArrivalClock(
    arrival: Arrival,
    freshnessConfig: FreshnessConfig = DEFAULT_FRESHNESS,
    zone: ZoneId = ZoneId.systemDefault(),
): String {
    val arrivalMs = estimatedArrivalAtMs(arrival)
    val dbusZone = resolveClockZone(freshnessConfig.clockTimeZoneId)
    val validated = validatedClockTime(
        clockTime = arrival.clockTime,
        fetchedAtMs = arrival.fetchedAtMs,
        minutesAtFetch = arrival.minutesAtFetch,
        zone = dbusZone,
        maxDriftMinutes = freshnessConfig.clockDriftMaxMinutes,
    )
    if (validated != null) {
        val instant = Instant.ofEpochMilli(arrivalMs)
        if (dbusZone.rules.getOffset(instant) == zone.rules.getOffset(instant)) {
            return validated
        }
    }
    return clockOf(arrivalMs, zone)
}
