package eus.busdonostia.app.domain

import eus.busdonostia.app.TestData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Búsqueda offline y cercanía sobre el catálogo real. */
class SearchTest {
    private val catalog = TestData.catalog

    private fun stops(q: String) = searchStops(catalog, q).joinToString(",") { it.cod }

    private fun lines(q: String) = searchLines(catalog, q).joinToString(",") { it.cod }

    // Esperados generados con `searchStops` / `searchLines` de packages/core/dist (mismo catálogo).

    @Test
    fun searchStopsParidadConCore() {
        assertEquals("340", stops("340"))
        assertEquals("34,340,341,344,345,347,348,349", stops("34"))
        assertEquals("1,34,56,79,102,238", stops("boulevard"))
        assertEquals("339,340,344,345,304,315", stops("pio baroja"))
        assertEquals("339,340,344,345,347,164,304,315", stops("PÍO"))
        assertEquals("1,10,11,12,13,14,15,16", stops("1"))
        assertEquals("40", stops("ondarreta"))
        assertEquals("5,50,51,52,53,54,55,56", stops("L5"))
        assertEquals("", stops("zzz"))
        assertEquals("", stops("   "))
    }

    @Test
    fun searchLinesParidadConCoreYGanaLaPublica() {
        assertEquals("28,26", lines("28")) // 26 tiene id interno 28
        assertEquals("32,28", lines("32")) // 32 es pública: gana a la 28 (id interno 32)
        assertEquals("B9", lines("B9"))
        assertEquals("B9", lines("b09"))
        assertEquals("17,28,31,35", lines("ospitaleak"))
        assertEquals("17,21,24,26,27,28,B4,B9", lines("amara"))
        assertEquals("21,23,24,25,26,27,28,29", lines("2"))
        assertEquals("", lines("zzz"))
    }

    @Test
    fun searchKeyQuitaAcentosYEspacios() {
        assertEquals("pio baroja", searchKey("  Pío   Baroja "))
        assertEquals("anorga", searchKey("AÑORGA"))
    }

    @Test
    fun cercanasSoloConCoordenadasYOrdenadas() {
        val boulevard = catalog.stopByCode("1")!!
        val nearby = nearbyStops(catalog, boulevard.lat!!, boulevard.lon!!)
        assertEquals(20, nearby.size)
        assertEquals("1", nearby.first().stop.cod)
        assertEquals(0L, nearby.first().meters)
        assertTrue(nearby.zipWithNext().all { (a, b) -> a.meters <= b.meters })
        assertTrue(nearby.all { it.stop.lat != null && it.stop.lon != null })
        // Las 34 sin coordenadas nunca entran, ni pidiendo todas.
        assertEquals(514, nearbyStops(catalog, boulevard.lat!!, boulevard.lon!!, limit = 1_000).size)
    }

    @Test
    fun minutosAPieA80MetrosPorMinuto() {
        // Con factor de ruta urbano por defecto (1.3) a 80 m/min.
        assertEquals(1, walkMinutes(0))
        assertEquals(2, walkMinutes(80))
        assertEquals(3, walkMinutes(140))
        assertEquals(27, walkMinutes(1_626))
        // Sin factor de ruta (línea recta explícita: routeFactor = 1.0).
        assertEquals(1, walkMinutes(80, routeFactor = 1.0))
        assertEquals(2, walkMinutes(81, routeFactor = 1.0))
        assertEquals(2, walkMinutes(140, routeFactor = 1.0))
    }

    @Test
    fun walkMinutesOrNullRespetaCotasDeDistanciaYTiempo() {
        val defaultGeo = GeoConfig()
        assertEquals(1, walkMinutesOrNull(0, defaultGeo))
        assertEquals(3, walkMinutesOrNull(140, defaultGeo))
        // Borde exacto de maxWalkMinutes (30 min con 4.8 km/h y factor 1.3): 1846 * 1.3 / 80 = 29.9975 -> 30.
        assertEquals(30, walkMinutesOrNull(1_846, defaultGeo))
        // Supera maxWalkMinutes (31 > 30) aunque metros <= maxWalkMeters.
        assertNull(walkMinutesOrNull(1_847, defaultGeo))
        assertNull(walkMinutesOrNull(2_000, defaultGeo))
        // Borde exacto de maxWalkMeters cuando maxWalkMinutes no recorta antes.
        val wideTimeGeo = GeoConfig(maxWalkMeters = 2_000, maxWalkMinutes = 40)
        assertEquals(33, walkMinutesOrNull(2_000, wideTimeGeo))
        assertNull(walkMinutesOrNull(2_001, wideTimeGeo))
        // Distancia negativa → null.
        assertNull(walkMinutesOrNull(-1, defaultGeo))
    }

    @Test
    fun nearbyStopsDevuelveNullEnWalkMinutesParaParadasLejanas() {
        val boulevard = catalog.stopByCode("1")!!
        val allFromBoulevard = nearbyStops(catalog, boulevard.lat!!, boulevard.lon!!, limit = 1_000)
        assertEquals(1, allFromBoulevard.first().walkMinutes)
        val farStops = allFromBoulevard.filter { it.meters > GeoConfig().maxWalkMeters.toLong() }
        assertTrue(farStops.isNotEmpty())
        assertTrue(farStops.all { it.walkMinutes == null })
    }

    @Test
    fun itinerariosYOrdenDeLineas() {
        // Alias interno 32 → línea pública 28 (sin parada gana la pública 32).
        assertTrue(catalog.itinerariesForLine("28").all { it.lineCod == "28" })
        assertTrue(catalog.itinerariesForLine("28").isNotEmpty())
        assertTrue(catalog.itinerariesForLine("32").all { it.lineCod == "32" })
        assertEquals(127, catalog.lines.sumOf { catalog.itinerariesForLine(it.cod).size })
        val sorted = sortLines(catalog.lines).map { it.cod }
        assertEquals(listOf("5", "8", "9"), sorted.take(3))
        assertEquals("46", sorted[sorted.indexOf("B1") - 1])
        assertEquals("B10", sorted.last())
    }
}
