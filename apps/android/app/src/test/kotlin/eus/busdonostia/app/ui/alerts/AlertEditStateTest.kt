package eus.busdonostia.app.ui.alerts

import eus.busdonostia.app.domain.AlertDraft
import eus.busdonostia.app.domain.QUICK_MINUTES
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AlertEditStateTest {
    @Test
    fun fivePresetsReflectTheSameMinuteAsTheSlider() {
        val expected = listOf(2, 5, 8, 10, 15)
        assertEquals(expected, QUICK_MINUTES)
        for (minutes in 1..30) {
            val state = AlertEditUiState(draft = AlertDraft(minutesAhead = minutes))
            val selected = QUICK_MINUTES.filter { isAdvancePresetSelected(state.draft.minutesAhead, it) }
            assertEquals("Selection at minute $minutes", expected.filter { it == minutes }, selected)
        }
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
    }
}
