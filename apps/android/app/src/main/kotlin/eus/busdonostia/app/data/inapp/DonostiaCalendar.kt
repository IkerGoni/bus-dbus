package eus.busdonostia.app.data.inapp

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Utilidades de calendario en `Europe/Madrid` (aisladas fuera de `domain/`). */
object DonostiaCalendar {
    const val DEFAULT_ZONE_ID = "Europe/Madrid"
    private const val MIN_SEASONAL_YEAR = 2000
    private const val MAX_SEASONAL_YEAR = 2100
    private val STRICT_ISO_DATE_REGEX = Regex("""^\d{4}-\d{2}-\d{2}$""")
    private val dateFormatter = DateTimeFormatter.ISO_LOCAL_DATE

    fun localDateKey(epochMs: Long, timeZoneId: String = DEFAULT_ZONE_ID): String {
        val zone = runCatching { ZoneId.of(timeZoneId) }.getOrDefault(ZoneId.of(DEFAULT_ZONE_ID))
        return Instant.ofEpochMilli(epochMs).atZone(zone).toLocalDate().format(dateFormatter)
    }

    /**
     * Convierte un rango de fechas ISO estricto `YYYY-MM-DD` (`[startDate, endDate)`) en
     * `Europe/Madrid` a marcas epoch UTC de forma segura frente a desbordamientos (`Long`).
     * Devuelve `null` si la zona no es `Europe/Madrid`, el formato no es estricto, el año
     * queda fuera de `[2000, 2100]` o `endDate <= startDate`.
     */
    fun dateRangeToEpochWindow(
        startDate: String,
        endDate: String,
        timeZoneId: String = DEFAULT_ZONE_ID,
    ): Pair<Long, Long>? {
        if (timeZoneId != DEFAULT_ZONE_ID) return null
        if (!STRICT_ISO_DATE_REGEX.matches(startDate) || !STRICT_ISO_DATE_REGEX.matches(endDate)) {
            return null
        }
        val zone = runCatching { ZoneId.of(DEFAULT_ZONE_ID) }.getOrNull() ?: return null
        val start = runCatching { LocalDate.parse(startDate, dateFormatter) }.getOrNull() ?: return null
        val end = runCatching { LocalDate.parse(endDate, dateFormatter) }.getOrNull() ?: return null
        if (start.year !in MIN_SEASONAL_YEAR..MAX_SEASONAL_YEAR || end.year !in MIN_SEASONAL_YEAR..MAX_SEASONAL_YEAR) {
            return null
        }
        if (!end.isAfter(start)) return null
        return runCatching {
            val startEpochMs = start.atStartOfDay(zone).toInstant().toEpochMilli()
            val endEpochMs = end.atStartOfDay(zone).toInstant().toEpochMilli()
            startEpochMs to endEpochMs
        }.getOrNull()
    }

    /** Próximo límite temporal (`start` o `end`) a partir de [nowMs], o `null` si ya terminó. */
    fun nextBoundaryEpochMs(
        nowMs: Long,
        startDate: String,
        endDate: String,
        timeZoneId: String = DEFAULT_ZONE_ID,
    ): Long? {
        val (startMs, endMs) = dateRangeToEpochWindow(startDate, endDate, timeZoneId) ?: return null
        return when {
            nowMs < startMs -> startMs
            nowMs < endMs -> endMs
            else -> null
        }
    }
}
