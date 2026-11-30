package eus.busdonostia.app.ui.components

import eus.busdonostia.app.domain.Arrival
import eus.busdonostia.app.domain.ArrivalRow
import eus.busdonostia.app.domain.ArrivalSource
import eus.busdonostia.app.domain.estimatedArrivalAtMs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

class ArrivalDisplayFormatterTest {
    @Test
    fun distantArrivalsUseClockAndKeepTheActualRelativeMinutes() {
        val zone = ZoneId.of("Europe/Madrid")
        val morning = Instant.parse("2026-11-30T11:36:00Z").toEpochMilli()
        val eightyThree = arrival(83, "13:59", morning)
        val oneHundredThirteen = arrival(113, "14:29", morning)
        for (item in listOf(eightyThree, oneHundredThirteen)) {
            assertEquals(ArrivalDisplayFormatter.Horizon.DISTANT, ArrivalDisplayFormatter.horizon(item.minutesAtFetch))
            assertEquals(10, ArrivalDisplayFormatter.initialAlertAdvance(item.minutesAtFetch))
        }
        assertEquals(ArrivalDisplayFormatter.RelativeTime(1, 23), ArrivalDisplayFormatter.relativeTime(83))
        assertEquals(ArrivalDisplayFormatter.RelativeTime(1, 53), ArrivalDisplayFormatter.relativeTime(113))
        assertEquals(Instant.parse("2026-11-30T12:59:00Z").toEpochMilli(), ArrivalDisplayFormatter.arrivalAtMs(eightyThree, zone))
        assertEquals(Instant.parse("2026-11-30T13:29:00Z").toEpochMilli(), ArrivalDisplayFormatter.arrivalAtMs(oneHundredThirteen, zone))
    }

    @Test
    fun clockAfterMidnightCarriesTheNextLocalDate() {
        val zone = ZoneId.of("Europe/Madrid")
        val evening = Instant.parse("2026-11-30T22:20:00Z").toEpochMilli()
        val afterMidnight = arrival(83, "00:43", evening)
        assertEquals(Instant.parse("2026-11-30T23:43:00Z").toEpochMilli(), ArrivalDisplayFormatter.arrivalAtMs(afterMidnight, zone))
        assertEquals(ArrivalDisplayFormatter.Horizon.FROZEN, ArrivalDisplayFormatter.horizon(0, frozen = true))
    }

    @Test
    fun walkingMinutesOnlyAppearThrough1200MetersAndPillEndsAt5000Meters() {
        val short = ArrivalDisplayFormatter.walkingDistance(350, 4)
        assertEquals(4, short?.minutes)
        assertEquals(14, ArrivalDisplayFormatter.walkingDistance(1_200, 14)?.minutes)
        // 1.200 m × factor de recorrido urbano 1,3 / 80 m/min = 19,5 → 20 min.
        assertEquals(20, ArrivalDisplayFormatter.walkingMinutes(1_200, speedKmh = 4.8))
        assertNull(ArrivalDisplayFormatter.walkingDistance(1_201, 15)?.minutes)
        assertNull(ArrivalDisplayFormatter.walkingMinutes(1_201, speedKmh = 4.8))
        assertNull(ArrivalDisplayFormatter.walkingDistance(2_400, 27)?.minutes)
        assertEquals(5_000L, ArrivalDisplayFormatter.walkingDistance(5_000, 60)?.meters)
        assertNull(ArrivalDisplayFormatter.walkingDistance(5_001, 61))
    }

    @Test
    fun imminentAlertTargetsTheNextBusInTheSameDirection() {
        val first = ArrivalRow("first", arrival(2), 2)
        val next = ArrivalRow("next", arrival(14), 14)
        assertNull(ArrivalDisplayFormatter.alertTarget(first, null))
        assertNull(ArrivalDisplayFormatter.alertTarget(first, next.copy(arrival = next.arrival.copy(destination = "Altza"))))
        assertEquals(next, ArrivalDisplayFormatter.alertTarget(first, next))
        assertEquals(next, ArrivalDisplayFormatter.alertTarget(next, null))
        assertEquals(
            (estimatedArrivalAtMs(first.arrival) + estimatedArrivalAtMs(next.arrival)) / 2,
            ArrivalDisplayFormatter.earliestArrivalAtMs(listOf(first, next), next),
        )
        assertEquals(3, ArrivalDisplayFormatter.initialAlertAdvance(5))
    }

    private fun arrival(minutes: Int, clock: String? = null, fetchedAt: Long = 0L) =
        Arrival("28", "32", "Ospitaleak", minutes, clock, ArrivalSource.SCHEDULED, fetchedAt, null)
}
