package eus.busdonostia.app.data.catalog

import eus.busdonostia.app.TestData
import eus.busdonostia.app.domain.CatalogIndex
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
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
    fun indiceDeDetalleConservaNombresAliasYOrdenDeItinerarios() {
        val index = CatalogIndex(catalog)
        assertEquals("Pío Baroja 10", index.stop("340")?.desc)
        assertNull(index.stop("???"))
        assertEquals("32", index.line("32")?.cod)
        assertEquals("B9", index.line("b09")?.cod)
        catalog.lines.forEach { line ->
            assertEquals(line, index.line(line.cod))
            assertEquals(catalog.itineraries.filter { it.lineId == line.id }, index.itineraries(line))
        }
    }
}
