package eus.busdonostia.app.ui.alerts

import eus.busdonostia.app.TestData
import eus.busdonostia.app.data.live.StopFeeds
import eus.busdonostia.app.domain.AlertDraft
import eus.busdonostia.app.domain.AlertsConfig
import eus.busdonostia.app.domain.Arrival
import eus.busdonostia.app.domain.ArrivalSource
import eus.busdonostia.app.domain.FreshnessConfig
import eus.busdonostia.app.domain.StopFeed
import eus.busdonostia.app.domain.StopFeedStatus
import eus.busdonostia.app.domain.UNKNOWN_DESTINATION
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
        assertFalse(state.copy(destinationAllowed = false).canSave)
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

    @Test
    fun preseedSoloSeAceptaConFilaUsableYRechazaCatalogoCaducadoLineaDistintaYMarcador() {
        val catalog = TestData.catalog
        val freshness = FreshnessConfig()
        val t0 = 1_700_000_000_000L
        val liveMartutene = Arrival("26", "26", "Martutene", 8, null, ArrivalSource.LIVE, t0, null)
        val schedBoulevard = Arrival("26", "26", "Boulevard", 14, null, ArrivalSource.SCHEDULED, t0, null)
        val feed = StopFeed(StopFeedStatus.OK, listOf(liveMartutene, schedBoulevard), null, t0, "Ubarburu 54")
        val entry = StopFeeds(latest = feed, lastValid = feed, history = listOf(feed))

        // Target fresco y de la misma línea -> conserva preseed (incluso si el feed aún está cargando).
        assertEquals(
            "Martutene",
            resolveVerifiedNewPreseed(
                request = AlertEditorRequest.New("445", "26", "Martutene", AlertArrivalTarget(liveMartutene, 8)),
                catalog = catalog,
                entry = null,
                nowMs = t0 + 10_000L,
                freshnessConfig = freshness,
            ),
        )
        // Target SCHEDULED con cabecera real -> aceptado.
        assertEquals(
            "Boulevard",
            resolveVerifiedNewPreseed(
                request = AlertEditorRequest.New("445", "26", "Boulevard", AlertArrivalTarget(schedBoulevard, 14)),
                catalog = catalog,
                entry = entry,
                nowMs = t0 + 10_000L,
                freshnessConfig = freshness,
            ),
        )
        // Sin target pero respaldado por el feed vivo actual -> aceptado.
        assertEquals(
            "Martutene",
            resolveVerifiedNewPreseed(
                request = AlertEditorRequest.New("445", "26", "martutene", target = null),
                catalog = catalog,
                entry = entry,
                nowMs = t0 + 10_000L,
                freshnessConfig = freshness,
            ),
        )
        // Cadena del catálogo en Ubarburu 54 L26 no observada en vivo -> rechazada (pasa a Any).
        assertNull(
            resolveVerifiedNewPreseed(
                request = AlertEditorRequest.New("445", "26", "Amara - Riberas - Poligono 27", target = null),
                catalog = catalog,
                entry = entry,
                nowMs = t0 + 10_000L,
                freshnessConfig = freshness,
            ),
        )
        // Feed caducado -> rechazado aunque haya target.
        assertNull(
            resolveVerifiedNewPreseed(
                request = AlertEditorRequest.New("445", "26", "Martutene", AlertArrivalTarget(liveMartutene, 8)),
                catalog = catalog,
                entry = entry,
                nowMs = t0 + 120_000L,
                freshnessConfig = freshness,
            ),
        )
        // Target de otra línea -> rechazado.
        val wrongLineArrival = Arrival("13", "13", "Altza", 8, null, ArrivalSource.LIVE, t0, null)
        assertNull(
            resolveVerifiedNewPreseed(
                request = AlertEditorRequest.New("445", "26", "Altza", AlertArrivalTarget(wrongLineArrival, 8)),
                catalog = catalog,
                entry = entry,
                nowMs = t0 + 10_000L,
                freshnessConfig = freshness,
            ),
        )
        // Marcador heredado `Servicio programado` o blanco -> rechazado (Any explícito).
        val legacyArrival = Arrival("26", "26", UNKNOWN_DESTINATION, 10, null, ArrivalSource.SCHEDULED, t0, null)
        assertNull(
            resolveVerifiedNewPreseed(
                request = AlertEditorRequest.New("445", "26", UNKNOWN_DESTINATION, AlertArrivalTarget(legacyArrival, 10)),
                catalog = catalog,
                entry = entry,
                nowMs = t0 + 10_000L,
                freshnessConfig = freshness,
            ),
        )
    }

    @Test
    fun seleccionYGuardadoRechazanNoVerificadosConservanGrafiaYProtegenCarrerasDeSondeo() {
        // Nuevo: rechaza cadena del catálogo o marcador heredado.
        assertEquals(
            false to null,
            resolveAllowedDestination(
                requested = "Amara - Riberas - Poligono 27",
                currentDraftDestination = null,
                observedLiveDestinations = listOf("Martutene"),
                verifiedSelection = null,
                preservedEditDestination = null,
                isEditing = false,
            ),
        )
        assertEquals(
            false to null,
            resolveAllowedDestination(
                requested = UNKNOWN_DESTINATION,
                currentDraftDestination = null,
                observedLiveDestinations = listOf("Martutene"),
                verifiedSelection = null,
                preservedEditDestination = null,
                isEditing = false,
            ),
        )
        // Carrera de sondeo: un destino ya verificado sigue permitido al guardar aunque desaparezca del feed.
        assertTrue(
            isDraftDestinationAllowedForSave(
                draftDestination = "Martutene",
                observedLiveDestinations = emptyList(),
                verifiedSelection = "Martutene",
                preservedEditDestination = null,
                isEditing = false,
            ),
        )
        assertFalse(
            isDraftDestinationAllowedForSave(
                draftDestination = "Amara - Riberas - Poligono 27",
                observedLiveDestinations = listOf("Martutene"),
                verifiedSelection = null,
                preservedEditDestination = null,
                isEditing = false,
            ),
        )
        // Edición: grafía guardada gana frente a variante normalizada y no reescribe marcador heredado.
        assertEquals(
            true to "Amara-Altza",
            resolveAllowedDestination(
                requested = "Amara - Altza",
                currentDraftDestination = null,
                observedLiveDestinations = listOf("Amara - Altza"),
                verifiedSelection = null,
                preservedEditDestination = "Amara-Altza",
                isEditing = true,
            ),
        )
        assertEquals(
            true to UNKNOWN_DESTINATION,
            resolveAllowedDestination(
                requested = null,
                currentDraftDestination = UNKNOWN_DESTINATION,
                observedLiveDestinations = emptyList(),
                verifiedSelection = null,
                preservedEditDestination = UNKNOWN_DESTINATION,
                isEditing = true,
            ),
        )
        assertTrue(
            isDraftDestinationAllowedForSave(
                draftDestination = UNKNOWN_DESTINATION,
                observedLiveDestinations = emptyList(),
                verifiedSelection = null,
                preservedEditDestination = UNKNOWN_DESTINATION,
                isEditing = true,
            ),
        )
    }
}
