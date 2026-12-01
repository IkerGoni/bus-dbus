package eus.busdonostia.app.ui.lines

import eus.busdonostia.app.TestData
import eus.busdonostia.app.domain.CatalogIndex
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** P1-6 · Lógica pura de la lista de líneas y del detalle (catálogo real). */
class LinesLogicTest {
    private val catalog = TestData.catalog
    private val index = CatalogIndex(catalog)

    @Test
    fun filaDeLineaLlevaElNombreDeLaLineaEnPrimerLugar() {
        val rows = lineRows(catalog, "", LinesFilter.ALL, emptySet()).associateBy { it.lineId }
        // 2 recorridos y 4 recorridos: el nombre visible es `destinations.first()`.
        assertEquals("Igeldo", rows.getValue("16").destinations.first())
        assertEquals("Errondo-Puio", rows.getValue("23").destinations.first())
        assertEquals("Amara-Ospitaleak-Miramon", rows.getValue("17").destinations.first())
        assertTrue(rows.getValue("B4").night)
        assertFalse(rows.getValue("23").night)
    }

    @Test
    fun filtrosConFavoritasYNocturnas() {
        val starred = setOf("23", "B9")
        assertEquals(listOf("23", "B9"), lineRows(catalog, "", LinesFilter.FAVORITES, starred).map { it.lineId })
        val night = lineRows(catalog, "", LinesFilter.NIGHT, starred)
        assertEquals(9, night.size)
        assertEquals(listOf("B9"), night.filter { it.starred }.map { it.lineId })
        // Búsqueda por destino combinada con filtro.
        assertEquals(setOf("23", "B9"), lineRows(catalog, "Errondo", LinesFilter.FAVORITES, starred).map { it.lineId }.toSet())
    }

    @Test
    fun detalleDeLineaDeCuatroRecorridos() {
        val state = lineDetailState(index, "23", 0, setOf("23"))
        assertEquals("23", state.line?.cod)
        assertTrue(state.starred)
        assertEquals(4, state.options.size)
        assertEquals(1, state.reverse)
        assertEquals(state.itineraries[0].stops, state.stops.map { it.stopId })
        assertEquals("San Bartolome 3", state.stops.first().name)
        assertEquals("Borroto 20", state.stops.last().name)

        val third = lineDetailState(index, "23", 2, emptySet())
        assertEquals(3, third.reverse)
        assertFalse(third.starred)
    }

    @Test
    fun detalleAceptaElAliasInternoYAcotaElIndice() {
        // `22` es el id interno de la 23: se resuelve a la línea pública.
        assertEquals("23", lineDetailState(index, "22", 0, emptySet()).line?.cod)
        val clamped = lineDetailState(index, "16", 99, emptySet())
        assertEquals(1, clamped.selected)
        assertEquals(0, clamped.reverse)
    }

    @Test
    fun detalleDeNocturnaSinVueltaEnElCatalogo() {
        val state = lineDetailState(index, "B1", 1, emptySet())
        assertTrue(state.stops.isEmpty())
        assertNull(state.reverse)
        assertNull(lineDetailState(index, "B1", 0, emptySet()).reverse)
    }

    @Test
    fun lineaInexistente() {
        val state = lineDetailState(index, "999", 0, emptySet())
        assertEquals(true, state.catalogReady)
        assertNull(state.line)
    }

    @Test
    fun claveDeLugarUsaElNombreYSiNoElCodigo() {
        assertEquals(stopPlaceKey("1", "Gipuzkoa Plaza"), stopPlaceKey("2", "gipuzkoa  plaza"))
        assertEquals("#7", stopPlaceKey("7", null))
        assertEquals("#7", stopPlaceKey("7", " "))
    }

    @Test
    fun separadoresPegadosAdmitenSaltoSoloEnPresentacionSinTocarDisplayDestination() {
        val raw38 = "Larratxo-Altza-Eskalantegi-Molinao"
        val breakable = breakableLineRouteText(raw38)
        assertEquals("Larratxo-\u200BAltza-\u200BEskalantegi-\u200BMolinao", breakable)
        // Idempotente y no duplica puntos de salto en separadores ya espaciados.
        assertEquals(breakable, breakableLineRouteText(breakable))
        assertEquals("Benta Berri - Añorga", breakableLineRouteText("Benta Berri - Añorga"))
        assertEquals("Pinudi/ Pinares - Mirakruz 14", breakableLineRouteText("Pinudi/ Pinares - Mirakruz 14"))
        assertEquals("Pinudi/\u200BPinares", breakableLineRouteText("Pinudi/Pinares"))
        // La identidad y la búsqueda del catálogo siguen intactas.
        assertEquals(raw38, eus.busdonostia.app.domain.displayDestination(raw38))
        assertEquals(listOf("38"), lineRows(catalog, "Eskalantegi", LinesFilter.ALL, emptySet()).map { it.lineId })
    }
}
