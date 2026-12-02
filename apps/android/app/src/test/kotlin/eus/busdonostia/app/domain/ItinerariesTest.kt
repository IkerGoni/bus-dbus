package eus.busdonostia.app.domain

import eus.busdonostia.app.TestData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** P1-6 · Selector de recorrido: opciones, agrupación por destino e inverso (catálogo real y casos sintéticos). */
class ItinerariesTest {
    private val index = CatalogIndex(TestData.catalog)

    private fun itinerariesOf(code: String): List<CatalogItinerary> = index.itineraries(checkNotNull(index.line(code)) { code })

    private fun name(stopId: String): String? = index.stop(stopId)?.desc

    private fun placeKey(stopId: String): String = name(stopId)?.let(::searchKey) ?: "#$stopId"

    private fun reverses(code: String): List<Int?> {
        val its = itinerariesOf(code)
        return its.indices.map { reverseItineraryIndex(its, it, ::placeKey) }
    }

    @Test
    fun lineasDeDosRecorridosSonInversasEntreSi() {
        for (code in listOf("16", "21", "32", "38", "41", "B2", "B9", "43", "45")) {
            assertEquals("línea $code", listOf(1, 0), reverses(code))
        }
    }

    @Test
    fun recorridoSinParadasNoTieneInversoNiLoEs() {
        // B1: la vuelta no trae paradas en el catálogo → ⇄ oculto en los dos sentidos.
        val its = itinerariesOf("B1")
        assertEquals(2, its.size)
        assertTrue(its[1].stops.isEmpty())
        assertEquals(listOf(null, null), reverses("B1"))
    }

    @Test
    fun lineasDeCuatroRecorridos() {
        for (code in listOf("17", "23", "27", "36", "37")) {
            assertEquals("línea $code", 4, itinerariesOf(code).size)
        }
        // 23: dos pares exactos (San Bartolome ⇄ Borroto 20, Gipuzkoa plaza II ⇄ Borroto 20).
        assertEquals(listOf(1, 0, 3, 2), reverses("23"))
        // 17: Miramon → Gros-Cocheras vuelve al origen del 0; Groseko Anbulatorioa → Anoeta no tiene vuelta.
        assertEquals(listOf(1, 0, 0, null), reverses("17"))
        assertEquals(listOf(1, 0, 1, null), reverses("27"))
        assertEquals(listOf(1, 0, 0, 1), reverses("36"))
        assertEquals(listOf(1, 0, 0, 1), reverses("37"))
    }

    @Test
    fun todasLasLineasTienenUnaOpcionPorRecorridoYNuncaSonSuPropioInverso() {
        for (line in TestData.catalog.lines) {
            val its = index.itineraries(line)
            assertTrue("línea ${line.cod} con al menos 2 recorridos", its.size >= 2)
            val options = itineraryOptions(its, ::name)
            assertEquals(its.indices.toList(), options.map { it.index })
            assertEquals(its.map { it.destination }, options.map { it.destination })
            assertEquals(its.map { it.stops.size }, options.map { it.stopCount })
            val groups = groupItineraryOptions(options)
            assertEquals("cada opción en un solo grupo", options, groups.flatMap { it.options }.sortedBy { it.index })
            its.indices.forEach { i ->
                val reverse = reverseItineraryIndex(its, i, ::placeKey)
                assertNotEquals("línea ${line.cod}", i, reverse)
                // Un inverso exacto es simétrico.
                if (reverse != null && isExactPair(its[i], its[reverse])) {
                    assertTrue(isExactPair(its[reverseItineraryIndex(its, reverse, ::placeKey)!!], its[reverse]))
                }
            }
        }
    }

    @Test
    fun origenEsLaPrimeraParadaYDestinoElDelCatalogo() {
        val options = itineraryOptions(itinerariesOf("23"), ::name)
        assertEquals("San Bartolome 3", options[0].origin)
        assertEquals("Errondo-Puio", options[0].destination)
        assertEquals(9, options[0].stopCount)
        assertEquals("Gipuzkoa plaza II", options[2].origin)
        assertTrue(options.none { it.ambiguous })
        assertEquals(4, groupItineraryOptions(options).size)
    }

    @Test
    fun agrupaPorDestinoYMarcaLosAmbiguos() {
        // 14: «Bidebieta» y «BIdebieta» son el mismo destino; hay que distinguirlos por origen.
        val options = itineraryOptions(itinerariesOf("14"), ::name)
        val groups = groupItineraryOptions(options)
        val bidebieta = groups.first { it.options.size > 1 }
        assertEquals("Bidebieta", bidebieta.destination)
        assertEquals(listOf(0, 4), bidebieta.options.map { it.index })
        assertTrue(bidebieta.options.all { it.ambiguous })
        assertEquals(listOf("Gipuzkoa Plaza", "Pinudi/ Pinares - Mirakruz 14"), bidebieta.options.map { it.origin })
        assertEquals(4, groups.size)
        assertFalse(groups.filter { it !== bidebieta }.any { group -> group.options.any { it.ambiguous } })
        // El orden de los grupos sigue la primera aparición.
        assertEquals(listOf(0, 1, 2, 3), groups.map { it.options.first().index })
    }

    @Test
    fun sinteticos_origenDesconocidoYPreferenciasDelInverso() {
        val its = listOf(
            CatalogItinerary("a", "1", "1", "Norte", listOf("A", "B", "C")),
            CatalogItinerary("b", "1", "1", "Sur", listOf("C2", "B2", "X")),
            CatalogItinerary("c", "1", "1", "Sur", listOf("C3", "A3")),
            CatalogItinerary("d", "1", "1", "Circular", listOf("A", "M", "A")),
            CatalogItinerary("e", "1", "1", "Vacío", emptyList()),
        )
        val names = mapOf("A" to "Plaza", "A3" to "Plaza", "C" to "Puerto", "C2" to "Puerto", "C3" to "Puerto")
        val key: (String) -> String = { id -> names[id]?.let(::searchKey) ?: "#$id" }
        // «c» es el inverso exacto de «a» y gana a «b», que solo sale del final de «a».
        assertEquals(2, reverseItineraryIndex(its, 0, key))
        // «b» no tiene inverso exacto: «a» termina donde sale «b» (vuelve a su origen).
        assertEquals(0, reverseItineraryIndex(its, 1, key))
        // Solo sale de mi final: «b» respecto de un recorrido que acaba en el Puerto sin vuelta a su origen.
        val onlyStartsAtEnd = listOf(its[1], CatalogItinerary("f", "1", "1", "Puerto", listOf("Q", "C")))
        assertEquals(0, reverseItineraryIndex(onlyStartsAtEnd, 1, key))
        // Circular y vacío: sin inverso.
        assertNull(reverseItineraryIndex(its, 3, key))
        assertNull(reverseItineraryIndex(its, 4, key))
        assertNull(reverseItineraryIndex(its, 99, key))

        val options = itineraryOptions(its, stopName = { names[it] })
        val unnamed = itineraryOptions(listOf(CatalogItinerary("g", "1", "1", "Sur", listOf("X", "A"))), stopName = { names[it] })
        assertNull("sin nombre en el catálogo no se inventa origen", unnamed.single().origin)
        assertNull("recorrido sin paradas: sin origen", options[4].origin)
        assertEquals(0, options[4].stopCount)
        assertEquals("Plaza", options[0].origin)
        assertTrue(options[1].ambiguous && options[2].ambiguous)
        assertFalse(options[0].ambiguous)
    }

    private fun isExactPair(a: CatalogItinerary, b: CatalogItinerary): Boolean =
        a.stops.isNotEmpty() && b.stops.isNotEmpty() &&
            placeKey(a.stops.first()) == placeKey(b.stops.last()) &&
            placeKey(a.stops.last()) == placeKey(b.stops.first())
}
