package eus.busdonostia.app.ui.components

import eus.busdonostia.app.domain.AlertsConfig
import eus.busdonostia.app.domain.Arrival
import eus.busdonostia.app.domain.ArrivalDisplayConfig
import eus.busdonostia.app.domain.ArrivalRow
import eus.busdonostia.app.domain.ArrivalSource
import eus.busdonostia.app.domain.FreshnessConfig
import eus.busdonostia.app.domain.GeoConfig
import eus.busdonostia.app.domain.estimatedArrivalAtMs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

class ArrivalDisplayFormatterTest {
    @Test
    fun distantArrivalsUsePhoneClockAndValidatedDbusClockWhenCoherent() {
        val zone = ZoneId.of("Europe/Madrid")
        val morning = Instant.parse("2026-11-30T11:36:00Z").toEpochMilli() // 12:36 CET
        val eightyThree = arrival(83, "13:59", morning)
        val oneHundredThirteen = arrival(113, "14:29", morning)
        for (item in listOf(eightyThree, oneHundredThirteen)) {
            assertEquals(ArrivalDisplayFormatter.Horizon.DISTANT, ArrivalDisplayFormatter.horizon(item.minutesAtFetch))
            assertEquals(10, ArrivalDisplayFormatter.initialAlertAdvance(item.minutesAtFetch))
        }
        assertEquals(ArrivalDisplayFormatter.RelativeTime(1, 23), ArrivalDisplayFormatter.relativeTime(83))
        assertEquals(ArrivalDisplayFormatter.RelativeTime(1, 53), ArrivalDisplayFormatter.relativeTime(113))
        assertEquals(Instant.parse("2026-11-30T12:59:00Z").toEpochMilli(), ArrivalDisplayFormatter.arrivalAtMs(eightyThree))
        assertEquals(Instant.parse("2026-11-30T13:29:00Z").toEpochMilli(), ArrivalDisplayFormatter.arrivalAtMs(oneHundredThirteen))
        assertEquals("13:59", ArrivalDisplayFormatter.arrivalClockText(eightyThree, FreshnessConfig(), zone))
        assertEquals("14:29", ArrivalDisplayFormatter.arrivalClockText(oneHundredThirteen, FreshnessConfig(), zone))
    }

    @Test
    fun clockAfterMidnightAndClockDriftAlwaysStayAnchoredToPhoneClock() {
        val zone = ZoneId.of("Europe/Madrid")
        val evening = Instant.parse("2026-11-30T22:20:00Z").toEpochMilli() // 23:20 CET -> +83 min = 00:43 CET
        val afterMidnight = arrival(83, "00:43", evening)
        assertEquals(Instant.parse("2026-11-30T23:43:00Z").toEpochMilli(), ArrivalDisplayFormatter.arrivalAtMs(afterMidnight))
        assertEquals("00:43", ArrivalDisplayFormatter.arrivalClockText(afterMidnight, FreshnessConfig(), zone))
        assertEquals(ArrivalDisplayFormatter.Horizon.FROZEN, ArrivalDisplayFormatter.horizon(0, frozen = true))

        // Desfase de +6 h y -6 h en la hora publicada por Dbus: se ignora y se usa fetchedAt + minutos.
        val driftedPlus = arrival(83, "06:43", evening)
        val driftedMinus = arrival(83, "18:43", evening)
        assertEquals(estimatedArrivalAtMs(driftedPlus), ArrivalDisplayFormatter.arrivalAtMs(driftedPlus))
        assertEquals(estimatedArrivalAtMs(driftedMinus), ArrivalDisplayFormatter.arrivalAtMs(driftedMinus))
        assertEquals("00:43", ArrivalDisplayFormatter.arrivalClockText(driftedPlus, FreshnessConfig(), zone))
        assertEquals("00:43", ArrivalDisplayFormatter.arrivalClockText(driftedMinus, FreshnessConfig(), zone))
    }

    @Test
    fun walkingDistanceAndMinutesConsumeGeoConfigThresholds() {
        val defaultGeo = GeoConfig()
        assertEquals(4, ArrivalDisplayFormatter.walkingDistance(350, 4, defaultGeo)?.minutes)
        assertEquals(20, ArrivalDisplayFormatter.walkingDistance(1_200, 20, defaultGeo)?.minutes)
        assertEquals(20, ArrivalDisplayFormatter.walkingMinutes(1_200, defaultGeo))
        // Límite exacto de 2 km y justo por encima (2000/2001 m).
        assertEquals(33, ArrivalDisplayFormatter.walkingDistance(2_000, 33, defaultGeo)?.minutes)
        assertEquals(33, ArrivalDisplayFormatter.walkingMinutes(2_000, defaultGeo))
        assertEquals(2_001L, ArrivalDisplayFormatter.walkingDistance(2_001, 33, defaultGeo)?.meters)
        assertNull(ArrivalDisplayFormatter.walkingDistance(2_001, 33, defaultGeo)?.minutes)
        assertNull(ArrivalDisplayFormatter.walkingMinutes(2_001, defaultGeo))
        // Límite exacto de 5 km y por encima (5000/5001 m): la distancia siempre se muestra.
        assertEquals(5_000L, ArrivalDisplayFormatter.walkingDistance(5_000, 60, defaultGeo)?.meters)
        assertNull(ArrivalDisplayFormatter.walkingDistance(5_000, 60, defaultGeo)?.minutes)
        assertEquals(5_001L, ArrivalDisplayFormatter.walkingDistance(5_001, 61, defaultGeo)?.meters)
        assertNull(ArrivalDisplayFormatter.walkingDistance(5_001, 61, defaultGeo)?.minutes)
        assertEquals(15_000L, ArrivalDisplayFormatter.walkingDistance(15_000, null, defaultGeo)?.meters)
        assertNull(ArrivalDisplayFormatter.walkingDistance(-1, 1, defaultGeo))

        val customGeo = GeoConfig(maxWalkMeters = 1_500, outOfNetworkMeters = 3_000, maxWalkMinutes = 25)
        assertEquals(25, ArrivalDisplayFormatter.walkingMinutes(1_500, customGeo))
        assertNull(ArrivalDisplayFormatter.walkingMinutes(1_501, customGeo))
        assertEquals(25, ArrivalDisplayFormatter.walkingDistance(1_500, 25, customGeo)?.minutes)
        assertNull(ArrivalDisplayFormatter.walkingDistance(1_500, 26, customGeo)?.minutes)
        assertEquals(3_000L, ArrivalDisplayFormatter.walkingDistance(3_000, 40, customGeo)?.meters)
        assertEquals(3_001L, ArrivalDisplayFormatter.walkingDistance(3_001, 41, customGeo)?.meters)
    }

    @Test
    fun imminentAlertAndHorizonsConsumeInjectedDisplayAndAlertsConfig() {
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

        val customDisplay = ArrivalDisplayConfig(arrivingMaxMin = 2, actionableMin = 7)
        assertEquals(ArrivalDisplayFormatter.Horizon.ARRIVING, ArrivalDisplayFormatter.horizon(2, config = customDisplay))
        assertEquals(ArrivalDisplayFormatter.Horizon.IMMINENT, ArrivalDisplayFormatter.horizon(6, config = customDisplay))
        assertEquals(ArrivalDisplayFormatter.Horizon.ACTIONABLE, ArrivalDisplayFormatter.horizon(7, config = customDisplay))
        assertNull(ArrivalDisplayFormatter.alertTarget(ArrivalRow("six", arrival(6), 6), null, customDisplay))

        val customAlerts = AlertsConfig(defaultActionableMinutesAhead = 8, defaultDistantMinutesAhead = 15, initialAdvanceMarginMinutes = 1)
        assertEquals(6, ArrivalDisplayFormatter.initialAlertAdvance(7, customAlerts))
        assertEquals(8, ArrivalDisplayFormatter.initialAlertAdvance(12, customAlerts))
        assertEquals(15, ArrivalDisplayFormatter.initialAlertAdvance(75, customAlerts))
    }

    private fun arrival(minutes: Int, clock: String? = null, fetchedAt: Long = 0L) =
        Arrival("28", "32", "Ospitaleak", minutes, clock, ArrivalSource.SCHEDULED, fetchedAt, null)
}
