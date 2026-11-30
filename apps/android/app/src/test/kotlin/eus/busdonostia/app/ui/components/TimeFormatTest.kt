package eus.busdonostia.app.ui.components

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import eus.busdonostia.app.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class TimeFormatTest {
    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
    }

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
    fun formatArrivalMinutesFormateaMinutosYHoras() {
        val nowLabel = context.getString(R.string.minutes_now)
        assertEquals(nowLabel, formatArrivalMinutes(context, 0))
        assertEquals(nowLabel, formatArrivalMinutes(context, -1))
        assertEquals("1 min", formatArrivalMinutes(context, 1))
        assertEquals("59 min", formatArrivalMinutes(context, 59))
        assertEquals("1 h", formatArrivalMinutes(context, 60))
        assertEquals("1 h 5 min", formatArrivalMinutes(context, 65))
        assertEquals("1 h 35 min", formatArrivalMinutes(context, 95))
        assertEquals("2 h", formatArrivalMinutes(context, 120))
        assertEquals("2 h 5 min", formatArrivalMinutes(context, 125))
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
    }

    @Test
    fun validatedClockTimeSoportaCruceDeMedianocheYZonaExplicita() {
        val utc = ZoneId.of("UTC")
        val beforeMidnight = Instant.parse("2026-06-01T23:58:00Z").toEpochMilli()

        assertEquals("00:03", validatedClockTime("00:03", beforeMidnight, minutesAtFetch = 5, zone = utc))
        assertEquals("23:59", validatedClockTime("23:59", beforeMidnight, minutesAtFetch = 5, zone = utc))
        assertEquals("00:08", validatedClockTime("00:08", beforeMidnight, minutesAtFetch = 5, zone = utc))
        assertNull(validatedClockTime("00:09", beforeMidnight, minutesAtFetch = 5, zone = utc))

        val afterMidnight = Instant.parse("2026-06-02T00:02:00Z").toEpochMilli()
        assertEquals("23:58", validatedClockTime("23:58", afterMidnight, minutesAtFetch = 0, zone = utc))
        assertNull(validatedClockTime("23:56", afterMidnight, minutesAtFetch = 0, zone = utc))

        val madrid = ZoneId.of("Europe/Madrid")
        val summerUtc = Instant.parse("2026-06-01T10:00:00Z").toEpochMilli() // 12:00 CEST
        assertEquals("12:15", validatedClockTime("12:15", summerUtc, minutesAtFetch = 15, zone = madrid))
        assertNull(validatedClockTime("10:15", summerUtc, minutesAtFetch = 15, zone = madrid))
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
