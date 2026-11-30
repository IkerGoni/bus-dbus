package eus.busdonostia.app.ui.alerts

import eus.busdonostia.app.data.live.StopFeeds
import eus.busdonostia.app.domain.AlertDraft
import eus.busdonostia.app.domain.AlertsConfig
import eus.busdonostia.app.domain.Arrival
import eus.busdonostia.app.domain.ArrivalSource
import eus.busdonostia.app.domain.FreshnessConfig
import eus.busdonostia.app.domain.StopFeed
import eus.busdonostia.app.domain.StopFeedStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AlertEditStateTest {
    @Test
    fun presetsFromConfigReflectTheSelectedMinuteAndDisableAtOrAboveEta() {
        val presets = AlertsConfig().quickPresetMinutes
        assertEquals(listOf(5, 10, 15), presets)
        val range = AlertsConfig().let { it.minMinutesAhead..it.maxMinutesAhead }
        for (minutes in range) {
            val state = AlertEditUiState(draft = AlertDraft(minutesAhead = minutes))
            val selected = presets.filter { isAdvancePresetSelected(state.draft.minutesAhead, it) }
            assertEquals("Selection at minute $minutes", presets.filter { it == minutes }, selected)
        }
        // Sin ETA: los tres presets están activos.
        assertEquals(listOf(true, true, true), presets.map { isAdvancePresetEnabled(it, range, etaMinutes = null) })
        // Con ETA = 10: 5 habilitado, 10 y 15 deshabilitados (>= ETA).
        assertEquals(listOf(true, false, false), presets.map { isAdvancePresetEnabled(it, range, etaMinutes = 10) })
        // Con ETA = 16: los tres habilitados.
        assertEquals(listOf(true, true, true), presets.map { isAdvancePresetEnabled(it, range, etaMinutes = 16) })
        // Con ETA = 5: todos deshabilitados.
        assertEquals(listOf(false, false, false), presets.map { isAdvancePresetEnabled(it, range, etaMinutes = 5) })
    }

    @Test
    fun saveRequiresAResolvedStopAndPublicLineAvailableAtThatStop() {
        val state = AlertEditUiState(
            loading = false,
            draft = AlertDraft(stopId = "340", lineId = "B4"),
            stopName = "Pío Baroja 10",
            stopLines = listOf("B4", "35"),
        )
        assertTrue(state.canSave)
        assertFalse(state.copy(draft = state.draft.copy(stopId = null)).canSave)
        assertFalse(state.copy(draft = state.draft.copy(lineId = null)).canSave)
        assertFalse(state.copy(stopName = null).canSave)
        assertFalse(state.copy(stopLines = listOf("35")).canSave)
        assertFalse(state.copy(saving = true).canSave)
        assertFalse(state.copy(notFound = true).canSave)
    }

    @Test
    fun expiredFeedReturnsErrorAndNeverExposesExpiredArrivalAsEta() {
        val t0 = 1_700_000_000_000L
        val arrival = Arrival("28", "32", "Ospitaleak", 12, "10:12", ArrivalSource.LIVE, t0, null)
        val feed = StopFeed(StopFeedStatus.OK, listOf(arrival), null, t0, "Boulevard 15")
        val entry = StopFeeds(latest = feed, lastValid = feed, history = listOf(feed))
        val draft = AlertDraft(stopId = "1281", lineId = "28", destination = "Ospitaleak", minutesAhead = 5)

        val (freshArrival, freshError) = resolveAlertTargetArrival(
            draft = draft,
            entry = entry,
            requestTarget = null,
            requestStopId = "1281",
            earliestArrivalAtMs = null,
            nowMs = t0 + 30_000L,
            freshnessConfig = FreshnessConfig(),
        )
        assertEquals(arrival, freshArrival)
        assertFalse(freshError)

        val (expiredArrival, expiredError) = resolveAlertTargetArrival(
            draft = draft,
            entry = entry,
            requestTarget = AlertArrivalTarget(arrival, 12, null),
            requestStopId = "1281",
            earliestArrivalAtMs = null,
            nowMs = t0 + 95_000L,
            freshnessConfig = FreshnessConfig(),
        )
        assertNull(expiredArrival)
        assertTrue(expiredError)
    }
}
