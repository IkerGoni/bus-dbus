package eus.busdonostia.app.domain

import eus.busdonostia.app.data.system.offsetAtMs
import eus.busdonostia.app.data.system.resolveClockZone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant
import java.util.TimeZone

/**
 * Regresión de deriva de reloj (P2-1): distingue una zona horaria extranjera en el dispositivo
 * (reloj UTC correcto + cálculo en `Europe/Madrid`, incluidos cambios DST y cruce de medianoche)
 * frente a un desfase real del reloj del dispositivo.
 */
class ClockDriftTest {
    private val freshness = FreshnessConfig(clockDriftMaxMinutes = 5, clockTimeZoneId = "Europe/Madrid")

    private fun withDeviceTimeZone(zoneId: String, block: () -> Unit) {
        val previous = TimeZone.getDefault()
        TimeZone.setDefault(TimeZone.getTimeZone(zoneId))
        try {
            block()
        } finally {
            TimeZone.setDefault(previous)
        }
    }

    private fun feedAt(fetchedAtMs: Long, minutesAtFetch: Int, clockTime: String): StopFeed = StopFeed(
        status = StopFeedStatus.OK,
        arrivals = listOf(
            Arrival("28", "32", "Ospitaleak", minutesAtFetch, clockTime, ArrivalSource.LIVE, fetchedAtMs, null),
        ),
        notice = null,
        fetchedAtMs = fetchedAtMs,
    )

    @Test
    fun zonaExtranjeraConRelojCorrectoNoProduceFalsaDerivaEnInviernoVeranoYMedianoche() {
        val madrid = resolveClockZone(freshness.clockTimeZoneId)
        val foreignZones = listOf("America/New_York", "America/Los_Angeles", "UTC", "Asia/Tokyo")

        // Invierno CET (UTC+1) con cruce de medianoche: 22:55Z = 23:55 CET + 10 min = 00:05 CET.
        val winterMidnightMs = Instant.parse("2026-01-15T22:55:00Z").toEpochMilli()
        // Verano CEST (UTC+2) con cruce de medianoche: 21:55Z = 23:55 CEST + 10 min = 00:05 CEST.
        val summerMidnightMs = Instant.parse("2026-07-15T21:55:00Z").toEpochMilli()

        for (deviceZone in foreignZones) {
            withDeviceTimeZone(deviceZone) {
                assertEquals(
                    "Invierno medianoche en $deviceZone",
                    0,
                    clockDriftMinutes("00:05", winterMidnightMs, 10, madrid::offsetAtMs),
                )
                assertNull(
                    "Sin falsa deriva en invierno medianoche ($deviceZone)",
                    detectClockDrift(listOf(feedAt(winterMidnightMs, 10, "00:05")), freshness, madrid::offsetAtMs),
                )
                assertEquals(
                    "Verano medianoche en $deviceZone",
                    0,
                    clockDriftMinutes("00:05", summerMidnightMs, 10, madrid::offsetAtMs),
                )
                assertNull(
                    "Sin falsa deriva en verano medianoche ($deviceZone)",
                    detectClockDrift(listOf(feedAt(summerMidnightMs, 10, "00:05")), freshness, madrid::offsetAtMs),
                )
            }
        }
    }

    @Test
    fun transicionesDstDeMadridPrimaveraYOtonoCalculanCeroDerivaInclusoDesdeZonaExtranjera() {
        val madrid = resolveClockZone(freshness.clockTimeZoneId)
        // Primavera 2026-03-29: 00:55Z = 01:55 CET; +10 min -> 01:05Z = 03:05 CEST (salto 02:00 -> 03:00).
        val springForwardMs = Instant.parse("2026-03-29T00:55:00Z").toEpochMilli()
        // Otoño 2026-10-25: 00:55Z = 02:55 CEST; +10 min -> 01:05Z = 02:05 CET (vuelta 03:00 -> 02:00).
        val fallBackMs = Instant.parse("2026-10-25T00:55:00Z").toEpochMilli()

        for (deviceZone in listOf("Europe/Madrid", "America/New_York", "Asia/Tokyo")) {
            withDeviceTimeZone(deviceZone) {
                assertEquals(
                    "DST primavera en $deviceZone",
                    0,
                    clockDriftMinutes("03:05", springForwardMs, 10, madrid::offsetAtMs),
                )
                assertNull(
                    "Sin falsa deriva en DST primavera ($deviceZone)",
                    detectClockDrift(listOf(feedAt(springForwardMs, 10, "03:05")), freshness, madrid::offsetAtMs),
                )

                assertEquals(
                    "DST otoño en $deviceZone",
                    0,
                    clockDriftMinutes("02:05", fallBackMs, 10, madrid::offsetAtMs),
                )
                assertNull(
                    "Sin falsa deriva en DST otoño ($deviceZone)",
                    detectClockDrift(listOf(feedAt(fallBackMs, 10, "02:05")), freshness, madrid::offsetAtMs),
                )
            }
        }
    }

    @Test
    fun derivaRealDelRelojSeDetectaConPrecisionEnCualquierZonaIncluyendoMedianoche() {
        val madrid = resolveClockZone(freshness.clockTimeZoneId)
        // Realidad Madrid: 11:10 CET (10:00Z + 10 min). El reloj del móvil está adelantado/atrasado.
        val realFetchMs = Instant.parse("2026-11-30T10:00:00Z").toEpochMilli()

        withDeviceTimeZone("America/New_York") {
            // Desfase genuino de 14 min (reloj del móvil 14 min atrás respecto a Dbus).
            val drift14 = detectClockDrift(
                listOf(feedAt(realFetchMs - 14 * 60_000L, 10, "11:10")),
                freshness,
                madrid::offsetAtMs,
            )
            assertNotNull(drift14)
            assertEquals(14, drift14!!.driftMinutes)

            // Desfase genuino de 1 h 35 min (95 min).
            val drift95 = detectClockDrift(
                listOf(feedAt(realFetchMs + 95 * 60_000L, 10, "11:10")),
                freshness,
                madrid::offsetAtMs,
            )
            assertNotNull(drift95)
            assertEquals(95, drift95!!.driftMinutes)

            // Desfase genuino de 6 h (360 min).
            val drift360 = detectClockDrift(
                listOf(feedAt(realFetchMs - 360 * 60_000L, 10, "11:10")),
                freshness,
                madrid::offsetAtMs,
            )
            assertNotNull(drift360)
            assertEquals(360, drift360!!.driftMinutes)

            // Desfase genuino cruzando medianoche: esperado 23:55 CET, Dbus 00:15 CET -> 20 min circulares.
            val beforeMidnightMs = Instant.parse("2026-01-15T22:45:00Z").toEpochMilli() // +10 min = 23:55 CET
            val midnightDrift = detectClockDrift(
                listOf(feedAt(beforeMidnightMs, 10, "00:15")),
                freshness,
                madrid::offsetAtMs,
            )
            assertNotNull(midnightDrift)
            assertEquals(20, midnightDrift!!.driftMinutes)
        }
    }
}
