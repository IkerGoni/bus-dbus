package eus.busdonostia.app.ui.components

import eus.busdonostia.app.data.system.DBUS_CLOCK_ZONE
import eus.busdonostia.app.data.system.offsetAtMs
import eus.busdonostia.app.data.system.resolveClockZone
import eus.busdonostia.app.domain.detectClockDrift
import eus.busdonostia.app.domain.Arrival
import eus.busdonostia.app.domain.ArrivalSource
import eus.busdonostia.app.domain.FreshnessConfig
import eus.busdonostia.app.domain.StopFeed
import eus.busdonostia.app.domain.StopFeedStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneId
import java.util.Locale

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

    @Test
    fun detectClockDriftDetectaDesfaseDe6HorasYSeLimpiaAlRecuperar() {
        val fetchedAtMs = Instant.parse("2026-11-30T10:00:00Z").toEpochMilli() // 11:00 CET -> +10 min = 11:10 CET
        val cfg = FreshnessConfig(clockDriftMaxMinutes = 5, clockTimeZoneId = "Europe/Madrid")
        val driftedFeed = StopFeed(
            status = StopFeedStatus.OK,
            arrivals = listOf(Arrival("28", "32", "Ospitaleak", 10, "17:10", ArrivalSource.LIVE, fetchedAtMs, null)),
            notice = null,
            fetchedAtMs = fetchedAtMs,
        )
        val zone = ZoneId.of(cfg.clockTimeZoneId)
        val drift = detectClockDrift(listOf(driftedFeed), cfg, zone::offsetAtMs)
        assertNotNull(drift)
        assertEquals(360, drift!!.driftMinutes)
        assertEquals(5, drift.thresholdMinutes)

        // Un refresco posterior coherente limpia el diagnóstico.
        val laterMs = fetchedAtMs + 60_000L
        val coherentFeed = StopFeed(
            status = StopFeedStatus.OK,
            arrivals = listOf(Arrival("28", "32", "Ospitaleak", 10, "11:11", ArrivalSource.LIVE, laterMs, null)),
            notice = null,
            fetchedAtMs = laterMs,
        )
        assertNull(
            detectClockDrift(
                listOf(driftedFeed, coherentFeed),
                cfg,
                zone::offsetAtMs,
            ),
        )
    }

    @Test
    fun formatosDeFechaMediaYHora24hSinAmPmEnTodosLosIdiomas() {
        val zone = ZoneId.of("Europe/Madrid")
        val afternoonMs = Instant.parse("2026-11-22T14:28:00Z").toEpochMilli() // 15:28 CET
        for (tag in listOf("es", "eu", "en")) {
            val locale = Locale.forLanguageTag(tag)
            val formatted = formatMediumDateTime24h(afternoonMs, locale, zone)
            assertTrue("Debe usar formato 24 h en $tag: $formatted", formatted.endsWith("15:28"))
            assertFalse("No debe contener AM/PM en $tag: $formatted", formatted.contains("PM", ignoreCase = true) || formatted.contains("AM", ignoreCase = true))
            val dateOnly = formatCatalogDate("2026-11-22T14:28:00Z", locale, zone)
            assertNotNull(dateOnly)
            assertTrue("Fecha media debe incluir el año en $tag: $dateOnly", dateOnly!!.contains("2026"))
        }
    }
}
