package eus.busdonostia.app.data.catalog

import eus.busdonostia.app.TestData
import eus.busdonostia.app.domain.CatalogLine
import eus.busdonostia.app.domain.mergeLineColors
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** `assets/catalog.json` generado por `mergeDebugCatalog` desde `packages/contracts/data/`. */
class CatalogTest {
    private val catalog = TestData.catalog

    @Test
    fun conteos() {
        assertEquals(548, catalog.stops.size)
        assertEquals(514, catalog.stops.count { it.lat != null && it.lon != null })
        assertEquals(39, catalog.lines.size)
        assertEquals(127, catalog.itineraries.size)
    }

    @Test
    fun coordenadasSoloParaParadasDelCatalogoYDentroDeDonostia() {
        assertEquals(catalog.stops.size, catalog.stops.map { it.cod }.toSet().size)
        catalog.stops.filter { it.lat != null }.forEach {
            assertTrue("${it.cod} fuera de rango", it.lat!! in 43.2..43.4 && it.lon!! in -2.1..-1.8)
        }
        // Las 34 sin coordenadas no se inventan.
        assertEquals(34, catalog.stops.count { it.lat == null && it.lon == null })
    }

    @Test
    fun atribucionesYMetadatos() {
        assertEquals(1, catalog.schemaVersion)
        assertEquals("© OpenStreetMap contributors, ODbL", catalog.coordinates.attribution)
        assertTrue(catalog.attribution.contains("Dbus"))
    }

    @Test
    fun paradaRealConLineasEItinerarios() {
        val pioBaroja = catalog.stops.single { it.cod == "340" }
        assertEquals("Pío Baroja 10", pioBaroja.desc)
        assertEquals(listOf("5", "16", "24", "35"), pioBaroja.lines)
        // Toda parada de un itinerario existe en el catálogo.
        val cods = catalog.stops.map { it.cod }.toSet()
        catalog.itineraries.forEach { it2 -> assertTrue(it2.id, cods.containsAll(it2.stops)) }
    }

    @Test
    fun catalogoIncluyeColoresOficialesNoCeroEnTodasLasLineas() {
        catalog.lines.forEach { line ->
            assertNotNull("Falta color oficial en línea ${line.cod}", line.color)
            assertNotEquals("Color 0 en línea ${line.cod}", 0, line.color)
        }
        val line28 = catalog.lines.single { it.cod == "28" }
        assertEquals(-811520, line28.color)
    }

    @Test
    fun mergeLineColorsUsaCatalogoComoBaseYPriorizaVivoIgnorandoCeros() {
        val fromCatalogOnly = mergeLineColors(catalog, emptyMap())
        assertEquals(catalog.lines.size, fromCatalogOnly.size)
        assertEquals(-811520, fromCatalogOnly["28"])

        val synthetic = catalog.copy(
            lines = listOf(
                CatalogLine(id = "32", cod = "028", color = -811520, destinations = emptyList(), stops = emptyList()),
                CatalogLine(id = "1", cod = "5", color = 0, destinations = emptyList(), stops = emptyList()),
                CatalogLine(id = "2", cod = "b04", color = null, destinations = emptyList(), stops = emptyList()),
                CatalogLine(id = "3", cod = "16", color = -16776961, destinations = emptyList(), stops = emptyList()),
            ),
        )
        val merged = mergeLineColors(
            catalog = synthetic,
            liveColors = mapOf(
                "L28" to -123456,
                "16" to 0,
                "05" to -11162842,
                "b04" to 0,
            ),
        )
        assertEquals(-123456, merged["28"])
        assertEquals(-16776961, merged["16"])
        assertEquals(-11162842, merged["5"])
        assertFalse(merged.containsKey("B4"))

        val withoutCatalog = mergeLineColors(null, mapOf("L28" to -811520, "5" to 0))
        assertEquals(mapOf("28" to -811520), withoutCatalog)
    }
}
