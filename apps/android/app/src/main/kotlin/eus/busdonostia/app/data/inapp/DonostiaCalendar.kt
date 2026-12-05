package eus.busdonostia.app.data.inapp

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Utilidades de calendario en `Europe/Madrid` (aisladas fuera de `domain/`). */
object DonostiaCalendar {
    const val DEFAULT_ZONE_ID = "Europe/Madrid"
    private val dateFormatter = DateTimeFormatter.ISO_LOCAL_DATE

    fun localDateKey(epochMs: Long, timeZoneId: String = DEFAULT_ZONE_ID): String {
        val zone = runCatching { ZoneId.of(timeZoneId) }.getOrDefault(ZoneId.of(DEFAULT_ZONE_ID))
        return Instant.ofEpochMilli(epochMs).atZone(zone).toLocalDate().format(dateFormatter)
    }

    /**
     * Convierte un rango de fechas ISO (`[startDate, endDate)`) a marcas epoch UTC en [timeZoneId].
     * Devuelve `null` si alguna fecha es inválida o `endDate <= startDate`.
     */
    fun dateRangeToEpochWindow(
        startDate: String,
        endDate: String,
        timeZoneId: String = DEFAULT_ZONE_ID,
    ): Pair<Long, Long>? {
        val zone = runCatching { ZoneId.of(timeZoneId) }.getOrNull() ?: return null
        val start = runCatching { LocalDate.parse(startDate, dateFormatter) }.getOrNull() ?: return null
        val end = runCatching { LocalDate.parse(endDate, dateFormatter) }.getOrNull() ?: return null
        if (!end.isAfter(start)) return null
        val startEpochMs = start.atStartOfDay(zone).toInstant().toEpochMilli()
        val endEpochMs = end.atStartOfDay(zone).toInstant().toEpochMilli()
        return startEpochMs to endEpochMs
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
