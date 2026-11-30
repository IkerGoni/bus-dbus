package eus.busdonostia.app.ui.stops

import eus.busdonostia.app.domain.CatalogStop
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StopSubtitleTest {
    @Test
    fun omiteRepeticionesDelNombreYConservaOtroDestino() {
        val stop = CatalogStop("42", "Pío Baroja 10", listOf("16"), listOf(" ", "PIO BAROJA 10", "Pio Baroja", "  Centro "))

        assertEquals("Centro", stopSubtitle(stop, hasHomonym = false))
        assertNull(stopSubtitle(stop.copy(destinations = listOf("Pío Baroja")), hasHomonym = false))
    }

    @Test
    fun conservaElSentidoDeLasParadasHomonimas() {
        val stop = CatalogStop("42", "Igeldo", listOf("16"), listOf("Igeldo"))
        val opposite = stop.copy(cod = "43", destinations = listOf("Boulevard"))

        assertEquals("Igeldo", stopSubtitle(stop, hasHomonym = true))
        assertEquals("Boulevard", stopSubtitle(opposite, hasHomonym = true))
    }
}
