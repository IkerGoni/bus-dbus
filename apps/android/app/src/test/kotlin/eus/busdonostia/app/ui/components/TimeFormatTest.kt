package eus.busdonostia.app.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

class TimeFormatTest {
    @Test
    fun splitArrivalMinutesDescomponeHorasYMinutosYCoerceNegativos() {
        assertEquals(ArrivalDurationParts(0, 0), splitArrivalMinutes(-5))
        assertEquals(ArrivalDurationParts(0, 0), splitArrivalMinutes(0))
        assertEquals(ArrivalDurationParts(0, 59), splitArrivalMinutes(59))
        assertEquals(ArrivalDurationParts(1, 0), splitArrivalMinutes(60))
        assertEquals(ArrivalDurationParts(1, 5), splitArrivalMinutes(65))
        assertEquals(ArrivalDurationParts(1, 35), splitArrivalMinutes(95))
        assertEquals(ArrivalDurationParts(2, 0), splitArrivalMinutes(120))
        assertEquals(ArrivalDurationParts(2, 5), splitArrivalMinutes(125))
    }

    @Test
    fun resolveClockZoneUsaEuropeMadridComoZonaPorDefectoYFallback() {
        val madrid = ZoneId.of("Europe/Madrid")
        assertEquals(madrid, DBUS_CLOCK_ZONE)
        assertEquals(madrid, resolveClockZone("Europe/Madrid"))
        assertEquals(ZoneId.of("UTC"), resolveClockZone("UTC"))
        assertEquals(madrid, resolveClockZone(""))
        assertEquals(madrid, resolveClockZone("Mars/Olympus"))
    }

    @Test
    fun validatedClockTimeAceptaCoincidenciaExactaYDriftDentroDeTolerancia() {
        val utc = ZoneId.of("UTC")
        val fetchedAtMs = Instant.parse("2026-06-01T10:00:00Z").toEpochMilli()

        assertEquals("10:15", validatedClockTime("10:15", fetchedAtMs, minutesAtFetch = 15, zone = utc))
        assertEquals("10:15", validatedClockTime(" 10:15 ", fetchedAtMs, minutesAtFetch = 15, zone = utc))
        assertEquals("10:20", validatedClockTime("10:20", fetchedAtMs, minutesAtFetch = 15, zone = utc))
        assertEquals("10:10", validatedClockTime("10:10", fetchedAtMs, minutesAtFetch = 15, zone = utc))
        assertNull(validatedClockTime("10:21", fetchedAtMs, minutesAtFetch = 15, zone = utc))
        assertNull(validatedClockTime("10:09", fetchedAtMs, minutesAtFetch = 15, zone = utc))

        assertNull(validatedClockTime("10:16", fetchedAtMs, minutesAtFetch = 15, zone = utc, maxDriftMinutes = 0))
        assertEquals("10:25", validatedClockTime("10:25", fetchedAtMs, minutesAtFetch = 15, zone = utc, maxDriftMinutes = 10))
    }

    @Test
    fun validatedClockTimeSoportaCruceDeMedianocheYZonaEuropeMadridPorDefecto() {
        val utc = ZoneId.of("UTC")
        val beforeMidnight = Instant.parse("2026-06-01T23:58:00Z").toEpochMilli()

        assertEquals("00:03", validatedClockTime("00:03", beforeMidnight, minutesAtFetch = 5, zone = utc))
        assertEquals("23:59", validatedClockTime("23:59", beforeMidnight, minutesAtFetch = 5, zone = utc))
        assertEquals("00:08", validatedClockTime("00:08", beforeMidnight, minutesAtFetch = 5, zone = utc))
        assertNull(validatedClockTime("00:09", beforeMidnight, minutesAtFetch = 5, zone = utc))

        val afterMidnight = Instant.parse("2026-06-02T00:02:00Z").toEpochMilli()
        assertEquals("23:58", validatedClockTime("23:58", afterMidnight, minutesAtFetch = 0, zone = utc))
        assertNull(validatedClockTime("23:56", afterMidnight, minutesAtFetch = 0, zone = utc))

        // Por defecto compara en Europe/Madrid (10:00Z en junio = 12:00 CEST, +15 min = 12:15).
        val summerUtc = Instant.parse("2026-06-01T10:00:00Z").toEpochMilli()
        assertEquals("12:15", validatedClockTime("12:15", summerUtc, minutesAtFetch = 15))
        assertNull(validatedClockTime("10:15", summerUtc, minutesAtFetch = 15))
    }

    @Test
    fun validatedClockTimeRechazaNulosYFormatosInvalidos() {
        val utc = ZoneId.of("UTC")
        val fetchedAtMs = Instant.parse("2026-06-01T07:00:00Z").toEpochMilli()

        assertNull(validatedClockTime(null, fetchedAtMs, minutesAtFetch = 10, zone = utc))
        assertNull(validatedClockTime("", fetchedAtMs, minutesAtFetch = 10, zone = utc))
        assertNull(validatedClockTime("7:10", fetchedAtMs, minutesAtFetch = 10, zone = utc))
        assertNull(validatedClockTime("24:00", fetchedAtMs, minutesAtFetch = 10, zone = utc))
        assertNull(validatedClockTime("07:60", fetchedAtMs, minutesAtFetch = 10, zone = utc))
        assertNull(validatedClockTime("--:--", fetchedAtMs, minutesAtFetch = 10, zone = utc))
    }
}
