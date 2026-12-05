package eus.busdonostia.app.domain.seasonal

import eus.busdonostia.app.data.inapp.DonostiaCalendar
import eus.busdonostia.app.domain.SeasonalConfig
import eus.busdonostia.app.ui.theme.MotionTokens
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

    @Test
    fun donostiaCalendarRechazaAnioExtremoYTimezoneNoMadridSinLanzarExcepcion() {
        assertNull(DonostiaCalendar.dateRangeToEpochWindow("2026-12-25", "+999999999-12-31", "Europe/Madrid"))
        assertNull(DonostiaCalendar.dateRangeToEpochWindow("2026-12-25", "2026-12-26", "UTC"))

        val extremeCfg = config.copy(endDate = "+999999999-12-31")
        val extremeRes = resolveSeasonal(extremeCfg, madridEpoch("2026-12-25T12:00:00+01:00"), DonostiaCalendar::dateRangeToEpochWindow)
        assertNull(extremeRes.activeEffectId)
        assertNull(extremeRes.nextBoundaryMs)

        val utcCfg = config.copy(timeZoneId = "UTC")
        val utcRes = resolveSeasonal(utcCfg, madridEpoch("2026-12-25T12:00:00+01:00"), DonostiaCalendar::dateRangeToEpochWindow)
        assertNull(utcRes.activeEffectId)
        assertNull(utcRes.nextBoundaryMs)
    }

    @Test
    fun trackerRecuerdaTodasLasVentanasDeLaSesionAunSiAlternan() {
        val tracker = SeasonalPlaybackTracker()
        val windowA = "snow:2026-12-25:2026-12-26:Europe/Madrid"
        val windowB = "snow:2027-01-01:2027-01-02:Europe/Madrid"

        assertTrue(tracker.tryClaimBurst(sessionId = 1L, windowKey = windowA))
        assertTrue(tracker.tryClaimBurst(sessionId = 1L, windowKey = windowB))
        assertFalse(tracker.tryClaimBurst(sessionId = 1L, windowKey = windowA))
        assertFalse(tracker.tryClaimBurst(sessionId = 1L, windowKey = windowB))

        // Nueva sesión sí habilita de nuevo
        assertTrue(tracker.tryClaimBurst(sessionId = 2L, windowKey = windowA))
    }

    @Test
    fun motionTokensEstacionalesColapsanConReducedMotion() {
        val full = MotionTokens.resolve(reducedMotion = false)
        assertEquals(MotionTokens.Seasonal.BURST_DURATION_MS, full.seasonalBurstDurationMs)
        assertEquals(MotionTokens.Seasonal.VERTICAL_TRAVEL_FRACTION, full.seasonalVerticalTravelFraction)
        assertEquals(MotionTokens.Seasonal.DRIFT_PRIMARY_FRACTION, full.seasonalDriftPrimaryFraction)
        assertEquals(MotionTokens.Seasonal.DRIFT_SECONDARY_FRACTION, full.seasonalDriftSecondaryFraction)
        assertEquals(MotionTokens.Seasonal.PARTICLE_MAX_ALPHA, full.seasonalParticleMaxAlpha)

        val zero = MotionTokens.resolve(reducedMotion = true)
        assertEquals(0, zero.seasonalBurstDurationMs)
        assertEquals(0f, zero.seasonalVerticalTravelFraction)
        assertEquals(0f, zero.seasonalDriftPrimaryFraction)
        assertEquals(0f, zero.seasonalDriftSecondaryFraction)
        assertEquals(1f, zero.seasonalParticleMaxAlpha)
        assertEquals(0f, zero.seasonalEnvelopeMidpointFraction)
    }
}
