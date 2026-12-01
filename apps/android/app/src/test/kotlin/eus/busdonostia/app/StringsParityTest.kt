package eus.busdonostia.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/** B14: `es` (values/), `eu` (values-eu/) y `en` (values-en/) tienen exactamente las mismas claves y ninguna vacía. */
class StringsParityTest {
    /** Todas las `<string>` de los `strings*.xml` de [dir]. */
    private fun load(dir: String): Map<String, String> {
        val files = File("src/main/res/$dir").listFiles { f -> f.name.startsWith("strings") && f.name.endsWith(".xml") }.orEmpty()
        assertTrue("No hay strings*.xml en $dir", files.any { it.name == "strings.xml" })
        return files.sortedBy { it.name }.flatMap { file ->
            val nodes = DocumentBuilderFactory.newInstance().newDocumentBuilder()
                .parse(file).getElementsByTagName("string")
            (0 until nodes.length).map { i ->
                val el = nodes.item(i)
                el.attributes.getNamedItem("name").nodeValue to el.textContent.trim()
            }
        }.toMap()
    }

    @Test
    fun esYEuTienenLasMismasClaves() {
        val es = load("values")
        val eu = load("values-eu")
        assertEquals(es.keys.sorted(), eu.keys.sorted())
    }

    @Test
    fun esYEnTienenLasMismasClaves() {
        val es = load("values")
        val en = load("values-en")
        assertEquals(es.keys.sorted(), en.keys.sorted())
    }

    @Test
    fun ningunTextoVacio() {
        (load("values") + load("values-eu").mapKeys { "eu:${it.key}" } + load("values-en").mapKeys { "en:${it.key}" })
            .forEach { (k, v) -> assertTrue("Texto vacío: $k", v.isNotEmpty()) }
    }

    @Test
    fun alertAlarmStringsContienenFormatoSegundos() {
        listOf("values", "values-eu", "values-en").forEach { dir ->
            val strings = load(dir)
            val hint = strings["alert_mode_alarm_hint"]
            val note = strings["alert_preview_alarm_note"]
            assertNotNull("alert_mode_alarm_hint debe existir en $dir", hint)
            assertNotNull("alert_preview_alarm_note debe existir en $dir", note)
            assertTrue("alert_mode_alarm_hint en $dir debe contener %1\$d: $hint", hint!!.contains("%1\$d"))
            assertTrue("alert_preview_alarm_note en $dir debe contener %1\$d: $note", note!!.contains("%1\$d"))
        }
    }

    @Test
    fun formatoHorarioYNotaPeatonalContienenPlaceholders() {
        listOf("values", "values-eu", "values-en").forEach { dir ->
            val strings = load(dir)
            val hoursShort = strings["hours_short"]
            val hoursMinutesShort = strings["hours_minutes_short"]
            val walkNote = strings["stops_walk_estimate_note"]
            val outOfNetwork = strings["stops_out_of_network"]
            assertNotNull("hours_short debe existir en $dir", hoursShort)
            assertNotNull("hours_minutes_short debe existir en $dir", hoursMinutesShort)
            assertNotNull("stops_walk_estimate_note debe existir en $dir", walkNote)
            assertNotNull("stops_out_of_network debe existir en $dir", outOfNetwork)
            assertTrue("hours_short en $dir debe contener %1\$d: $hoursShort", hoursShort!!.contains("%1\$d"))
            assertTrue(
                "hours_minutes_short en $dir debe contener %1\$d y %2\$d: $hoursMinutesShort",
                hoursMinutesShort!!.contains("%1\$d") && hoursMinutesShort.contains("%2\$d"),
            )
            assertTrue("stops_walk_estimate_note en $dir no debe explicar m/min: $walkNote", !walkNote!!.contains("%1\$d") && !walkNote.contains("m/min"))
            assertTrue("stops_out_of_network en $dir debe contener %1\$s: $outOfNetwork", outOfNetwork!!.contains("%1\$s"))
        }
    }

    @Test
    fun badgeNocturnoA11yContienePlaceholderEnTodosLosIdiomas() {
        listOf("values", "values-eu", "values-en").forEach { dir ->
            val strings = load(dir)
            val nightLine = strings["a11y_line_night"]
            assertNotNull("a11y_line_night debe existir en $dir", nightLine)
            assertTrue("a11y_line_night en $dir debe contener %1\$s: $nightLine", nightLine!!.contains("%1\$s"))
        }
    }
}
