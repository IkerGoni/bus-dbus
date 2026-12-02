package eus.busdonostia.app.ui.lines

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/**
 * P1-6 · Paridad ES/EU/EN de los textos de Líneas, incluidos los `<plurals>` que
 * `StringsParityTest` no cubre: mismas claves, mismas cantidades y mismos marcadores.
 */
class LinesStringsParityTest {
    private val locales = listOf("values", "values-eu", "values-en")
    private val placeholder = Regex("%\\d+\\$[sd]")

    /** clave (o `clave#cantidad`) → texto, de las entradas `lines_*` de todos los `strings*.xml`. */
    private fun load(dir: String): Map<String, String> {
        val files = File("src/main/res/$dir").listFiles { f -> f.name.startsWith("strings") && f.name.endsWith(".xml") }.orEmpty()
        assertTrue("Falta strings_lines.xml en $dir", files.any { it.name == "strings_lines.xml" })
        return files.flatMap { file ->
            val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
            val strings = doc.getElementsByTagName("string")
            val plurals = doc.getElementsByTagName("plurals")
            val single = (0 until strings.length).map { strings.item(it) }
                .map { it.attributes.getNamedItem("name").nodeValue to it.textContent.trim() }
            val counted = (0 until plurals.length).map { plurals.item(it) }.flatMap { node ->
                val name = node.attributes.getNamedItem("name").nodeValue
                val items = node.childNodes
                (0 until items.length).map { items.item(it) }.filter { it.nodeName == "item" }
                    .map { "$name#${it.attributes.getNamedItem("quantity").nodeValue}" to it.textContent.trim() }
            }
            single + counted
        }.filter { it.first.startsWith("lines_") }.toMap()
    }

    @Test
    fun clavesYMarcadoresIgualesEnLosTresIdiomas() {
        val (es, eu, en) = locales.map(::load)
        assertEquals(es.keys.sorted(), eu.keys.sorted())
        assertEquals(es.keys.sorted(), en.keys.sorted())
        for (key in es.keys) {
            val expected = placeholder.findAll(es.getValue(key)).map { it.value }.toSet()
            assertEquals("eu:$key", expected, placeholder.findAll(eu.getValue(key)).map { it.value }.toSet())
            assertEquals("en:$key", expected, placeholder.findAll(en.getValue(key)).map { it.value }.toSet())
            listOf(es, eu, en).forEach { assertTrue("vacío: $key", it.getValue(key).isNotEmpty()) }
        }
    }

    @Test
    fun filtroDeFavoritasSinEstrellaEnElTexto() {
        // La ★ la pone el icono del segmented: no se duplica en la etiqueta.
        locales.map(::load).forEach { assertFalse(it.getValue("lines_filter_favorites").contains("★")) }
    }

    @Test
    fun selectorLlevaOrigenDestinoYParadas() {
        locales.map(::load).forEach { texts ->
            listOf("one", "other").forEach { q ->
                val route = texts.getValue("lines_itinerary_route#$q")
                assertTrue(route, route.contains("%1\$s → %2\$s"))
                assertTrue(route, route.contains("%3\$d"))
            }
        }
    }
}
