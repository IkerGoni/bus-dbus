package eus.busdonostia.app.domain

import eus.busdonostia.app.TestData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * E1 · `displayDestination` solo pinta. El cotejo de avisos con Dbus (`destinationsMatch`,
 * `findMatchingArrival`, `firingDestination`) sigue trabajando con el texto crudo: si se le pasara
 * el nombre visible, «BentaBerri-…» de la API dejaría de casar con el aviso.
 */
class AlertRawMatchingTest {
    private val raw = "BentaBerri-Berio-Añorga-Belartza"
    private val shown = displayDestination(raw)

    private fun arrival(destination: String) =
        Arrival("25", "26", destination, 3, null, ArrivalSource.LIVE, 0L, null)

    private fun rule(destination: String?) = AlertRule(
        id = "r",
        stopId = "1",
        stopName = "Estaciones- Renfe- Bus- Geltokiak",
        lineId = "25",
        destination = destination,
        minutesAhead = 5,
        createdAtMs = 0L,
    )

    @Test
    fun elDestinoDelCatalogoEsSucioYSuNombreVisibleNoCotejaConLaApi() {
        assertTrue(TestData.catalog.itineraries.any { it.destination == raw })
        assertEquals("Benta Berri-Berio-Añorga-Belartza", shown)
        assertNotEquals(raw, shown)
        assertFalse("el nombre visible no es un alias de cotejo", destinationsMatch(raw, shown))
        assertTrue(destinationsMatch(raw, raw))
    }

    @Test
    fun avisoGuardadoConTextoCrudoDisparaConLaLlegadaCruda() {
        val bus = arrival(raw)
        assertEquals(bus, findMatchingArrival(listOf(bus), "25", rule(raw).destination, 5, 0L))
        assertNull(
            "un aviso guardado con el nombre visible perdería el bus",
            findMatchingArrival(listOf(bus), "25", rule(shown).destination, 5, 0L),
        )
    }

    @Test
    fun firingDestinationDevuelveElTextoCrudoYSoloLaNotificacionLoNormaliza() {
        assertEquals(raw, firingDestination(rule(raw), arrival(raw)))
        assertEquals(raw, firingDestination(rule(raw), arrival(" ")))
        assertEquals("Estaciones- Renfe- Bus- Geltokiak", rule(raw).stopName)
    }
}
