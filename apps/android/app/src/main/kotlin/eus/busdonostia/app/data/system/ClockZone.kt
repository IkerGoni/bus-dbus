package eus.busdonostia.app.data.system

import eus.busdonostia.app.domain.FreshnessConfig
import java.time.Instant
import java.time.ZoneId

/** Zona horaria por defecto para las horas `HH:mm` publicadas por Dbus. */
val DBUS_CLOCK_ZONE: ZoneId = ZoneId.of(FreshnessConfig().clockTimeZoneId)

/** Resuelve un ID IANA de zona horaria con fallback seguro a [DBUS_CLOCK_ZONE]. */
fun resolveClockZone(zoneId: String): ZoneId =
    runCatching { ZoneId.of(zoneId) }.getOrDefault(DBUS_CLOCK_ZONE)

fun ZoneId.offsetAtMs(epochMs: Long): Long = rules.getOffset(Instant.ofEpochMilli(epochMs)).totalSeconds * 1_000L
