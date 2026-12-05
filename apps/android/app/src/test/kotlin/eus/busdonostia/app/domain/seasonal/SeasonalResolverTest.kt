package eus.busdonostia.app.domain.seasonal

import eus.busdonostia.app.data.inapp.DonostiaCalendar
import eus.busdonostia.app.domain.SeasonalConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZonedDateTime

class SeasonalResolverTest {
    private val config = SeasonalConfig(
        enabled = true,
        effectId = "snow",
        startDate = "2026-12-25",
        endDate = "2026-12-26",
        timeZoneId = "Europe/Madrid",
    )

    private fun madridEpoch(iso: String): Long =
        ZonedDateTime.parse(iso).toInstant().toEpochMilli()

    @Test
    fun ventanaEstacionalUsaLimitesSemiabiertosEnEuropeMadrid() {
        val beforeStart = madridEpoch("2026-12-24T23:59:59+01:00")
        val exactStart = madridEpoch("2026-12-25T00:00:00+01:00")
        val inside = madridEpoch("2026-12-25T14:30:00+01:00")
        val exactEnd = madridEpoch("2026-12-26T00:00:00+01:00")

        val resBefore = resolveSeasonal(config, beforeStart, DonostiaCalendar::dateRangeToEpochWindow)
        assertNull(resBefore.activeEffectId)
        assertEquals(exactStart, resBefore.nextBoundaryMs)

        val resStart = resolveSeasonal(config, exactStart, DonostiaCalendar::dateRangeToEpochWindow)
        assertEquals("snow", resStart.activeEffectId)
        assertEquals(exactEnd, resStart.nextBoundaryMs)

        val resInside = resolveSeasonal(config, inside, DonostiaCalendar::dateRangeToEpochWindow)
        assertEquals("snow", resInside.activeEffectId)
        assertEquals(exactEnd, resInside.nextBoundaryMs)

        val resEnd = resolveSeasonal(config, exactEnd, DonostiaCalendar::dateRangeToEpochWindow)
        assertNull(resEnd.activeEffectId)
        assertNull(resEnd.nextBoundaryMs)
    }

    @Test
    fun trackerPermiteMaximoUnaRafagaPorVentanaYSesion() {
        val tracker = SeasonalPlaybackTracker()
        val windowKey = "snow:2026-12-25:2026-12-26:Europe/Madrid"
        assertTrue(tracker.tryClaimBurst(sessionId = 1L, windowKey = windowKey))
        // Recreación o dispose de Inicio en la misma sesión no vuelve a disparar
        assertFalse(tracker.tryClaimBurst(sessionId = 1L, windowKey = windowKey))
        // Nueva sesión de primer plano permite volver a reproducir una vez
        assertTrue(tracker.tryClaimBurst(sessionId = 2L, windowKey = windowKey))
    }

    @Test
    fun horarioDeVeranoEnMadridCalculaLimitesExactos() {
        val summer = config.copy(startDate = "2026-07-01", endDate = "2026-07-02")
        val (startMs, endMs) = DonostiaCalendar.dateRangeToEpochWindow(
            summer.startDate,
            summer.endDate,
            summer.timeZoneId,
        )!!
        assertEquals(madridEpoch("2026-07-01T00:00:00+02:00"), startMs)
        assertEquals(madridEpoch("2026-07-02T00:00:00+02:00"), endMs)
    }
}
