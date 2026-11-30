package eus.busdonostia.app.domain

import eus.busdonostia.app.TestData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Normalización visual de nombres de paradas y destinos (`displayDestination`). */
class DisplayNamesTest {

    // ── Regla 1: trim y colapsar espacios/tabulaciones ──

    @Test
    fun regla1RecortaYColapsaEspaciosYTabulaciones() {
        assertEquals("", displayDestination(""))
        assertEquals("", displayDestination("   \t\n  "))
        assertEquals("Boulevard 9", displayDestination("  Boulevard 9  "))
        assertEquals("Askatasuna 21", displayDestination("Askatasuna  21"))
        assertEquals("Lugaritz - Euskotren", displayDestination("Lugaritz -  Euskotren"))
        assertEquals("Urbieta 12", displayDestination("Urbieta 12 "))
        assertEquals("Amara Ospitaleak", displayDestination("\tAmara\t\t  Ospitaleak\n"))
    }

    // ── Regla 2: guiones (-) y rayas (–) ──

    @Test
    fun regla2RespetaGuionesCanonicosYCorrigeAsimetricos() {
        // Formas canónicas intactas: A-B y A - B.
        assertEquals("Amara-Intxaurrondo-Altza", displayDestination("Amara-Intxaurrondo-Altza"))
        assertEquals("Errondo-Puio", displayDestination("Errondo-Puio"))
        assertEquals("Amara - Ospitaleak - Miramon", displayDestination("Amara - Ospitaleak - Miramon"))
        assertEquals("Amara–Intxaurrondo", displayDestination("Amara–Intxaurrondo"))
        assertEquals("Amara – Ospitaleak", displayDestination("Amara – Ospitaleak"))

        // Asimétricos → A - B (tanto guion como raya).
        assertEquals("Errondo - J.M. Salaberria", displayDestination("Errondo -J.M. Salaberria"))
        assertEquals(
            "Estaciones - Renfe - Bus - Geltokiak",
            displayDestination("Estaciones- Renfe- Bus- Geltokiak"),
        )
        assertEquals("Gurutzealde - Heriz 153", displayDestination("Gurutzealde- Heriz 153"))
        assertEquals("Melodi - Lugaritz", displayDestination("Melodi- Lugaritz"))
        assertEquals("A - B - C", displayDestination("A -B- C"))
        assertEquals("Errondo – J.M. Salaberria", displayDestination("Errondo –J.M. Salaberria"))
        assertEquals("Estaciones – Renfe – Bus", displayDestination("Estaciones– Renfe– Bus"))

        // Extremos y guiones contiguos: estables e idempotentes.
        assertEquals("-", displayDestination("-"))
        assertEquals("-", displayDestination(" - "))
        assertEquals("-Amara", displayDestination("-Amara"))
        assertEquals("Amara-", displayDestination("Amara-"))
        assertEquals("A-- B", displayDestination("A-- B"))
        assertEquals("A - - B", displayDestination("A- -B"))
    }

    // ── Regla 3: palabras pegadas sin romper abreviaturas ni siglas ──

    @Test
    fun regla3SeparaPalabrasPegadasSinTocarAbreviaturasNiSiglas() {
        assertEquals("San Roque", displayDestination("SanRoque"))
        assertEquals("Benta Berri", displayDestination("BentaBerri"))
        assertEquals(
            "Benta Berri-Berio-Añorga-Belartza",
            displayDestination("BentaBerri-Berio-Añorga-Belartza"),
        )
        assertEquals("San Ángel", displayDestination("SanÁngel"))
        assertEquals("Aña Berri", displayDestination("AñaBerri"))

        // Abreviaturas con punto intactas.
        assertEquals("J.M.", displayDestination("J.M."))
        assertEquals("J.M.Salaberria 27", displayDestination("J.M.Salaberria 27"))
        assertEquals("Avda.Libertad - Gros - Intxaurrondo", displayDestination("Avda.Libertad - Gros - Intxaurrondo"))
        assertEquals("P.M.Collado", displayDestination("P.M.Collado"))
        assertEquals("Pio XII.a", displayDestination("Pio XII.a"))
        assertEquals("N.A.", displayDestination("N.A."))

        // Siglas y códigos alfanuméricos intactos.
        assertEquals("UPV", displayDestination("UPV"))
        assertEquals("EHU", displayDestination("EHU"))
        assertEquals("IES", displayDestination("IES"))
        assertEquals("UPV/EHU", displayDestination("UPV/EHU"))
        assertEquals("Antiguo-Estaciones RENFE-Bus Geltokiak", displayDestination("Antiguo-Estaciones RENFE-Bus Geltokiak"))
        assertEquals("B4", displayDestination("B4"))
        assertEquals("B9", displayDestination("B9"))
        assertEquals("B10", displayDestination("B10"))
    }

    // ── Regla 4: dos mayúsculas iniciales seguidas de minúsculas ──

    @Test
    fun regla4CorrigeDosMayusculasInicialesYRespetaSiglas() {
        assertEquals("Bidebieta", displayDestination("BIdebieta"))
        assertEquals("Bidebieta-Altza", displayDestination("BIdebieta-Altza"))
        assertEquals("Benta Berri", displayDestination("BEntaBerri"))
        assertEquals("Bídebieta", displayDestination("BÍdebieta"))
        assertEquals("Óriba", displayDestination("ÓRiba"))

        // Palabras totalmente en mayúsculas y siglas declinadas (3+ mayúsculas) intactas.
        assertEquals("UPV", displayDestination("UPV"))
        assertEquals("EHU", displayDestination("EHU"))
        assertEquals("IES", displayDestination("IES"))
        assertEquals("BI", displayDestination("BI"))
        assertEquals("AMARA", displayDestination("AMARA"))
        assertEquals("RENFE", displayDestination("RENFE"))
        assertEquals("II", displayDestination("II"))
        assertEquals("XII", displayDestination("XII"))
        assertEquals("XXIII", displayDestination("XXIII"))
        assertEquals("EHUko", displayDestination("EHUko"))
        assertEquals("UPVko", displayDestination("UPVko"))
    }

    // ── Regla 5: sin title-case general e idempotencia ──

    @Test
    fun regla5SinTitleCaseGeneralEIdempotente() {
        assertEquals("Pinu bidea / C. de los Pinos", displayDestination("Pinu bidea / C. de los Pinos"))
        assertEquals("Aiete jauregia / Palacio Aiete II", displayDestination("Aiete jauregia / Palacio Aiete II"))
        assertEquals("Resurrección Mª de Azkue 32", displayDestination("Resurrección Mª de Azkue 32"))

        val casos = listOf(
            "",
            "   \t  ",
            "SanRoque",
            "BentaBerri",
            "BentaBerri-Berio-Añorga-Belartza",
            "BIdebieta",
            "BEntaBerri",
            "Errondo -J.M. Salaberria",
            "Estaciones- Renfe- Bus- Geltokiak",
            "Amara-Intxaurrondo-Altza",
            "Errondo-Puio",
            "A –B– C",
            "A-- B",
            "A- -B",
            "J.M.",
            "UPV",
            "EHU",
            "IES",
            "B4",
            "EHUko",
        )
        for (raw in casos) {
            val once = displayDestination(raw)
            val twice = displayDestination(once)
            assertEquals("No idempotente para «$raw»", once, twice)
        }
    }

    // ── Catálogo completo empaquetado ──

    @Test
    fun catalogoCompletoIdempotenteYCambiosAcotados() {
        val catalog = TestData.catalog
        assertTrue(catalog.stops.isNotEmpty())
        assertTrue(catalog.itineraries.isNotEmpty())
        assertTrue(catalog.lines.isNotEmpty())

        val originsByName = linkedMapOf<String, MutableSet<String>>()
        fun register(name: String, origin: String) {
            originsByName.getOrPut(name) { linkedSetOf() }.add(origin)
        }

        catalog.stops.forEach { stop ->
            register(stop.desc, "stop.desc")
            stop.destinations.forEach { dest -> register(dest, "stop.destination") }
        }
        catalog.itineraries.forEach { itinerary ->
            register(itinerary.destination, "itinerary.destination")
        }
        catalog.lines.forEach { line ->
            line.destinations.forEach { dest -> register(dest, "line.destination") }
        }

        val changed = mutableListOf<Triple<String, String, Set<String>>>()
        for ((raw, origins) in originsByName) {
            val displayed = displayDestination(raw)

            // 1. Idempotencia estricta.
            assertEquals("No idempotente en catálogo para «$raw»", displayed, displayDestination(displayed))

            // 2. Sin espacios en extremos, sin tabulaciones ni dobles espacios.
            assertEquals("Sin espacios en extremos para «$raw»", displayed.trim(), displayed)
            assertFalse("Espacio doble en «$displayed»", displayed.contains("  "))
            assertFalse("Tabulación en «$displayed»", displayed.contains('\t'))

            // 3. Ningún cambio fuera de espaciado, separación minúscula+Mayúscula o 2ª mayúscula.
            assertOnlyAllowedTransformations(raw, displayed)

            if (displayed != raw) {
                changed += Triple(raw, displayed, origins)
            }
        }

        changed.sortBy { it.first }
        println("=== displayDestination: cambios en el catálogo (${changed.size} de ${originsByName.size} nombres únicos) ===")
        for ((before, after, origins) in changed) {
            println("  \"$before\" -> \"$after\"  [${origins.joinToString(", ")}]")
        }
        assertTrue("Se esperaban correcciones reales en el catálogo", changed.isNotEmpty())
    }

    // ── No se usa para cotejar: datos crudos intactos ──

    @Test
    fun noSeUsaParaCotejarYDatosCrudosDelCatalogoSiguenIntactos() {
        val catalog = TestData.catalog

        // El catálogo empaquetado conserva sus textos crudos sin normalizar.
        assertTrue(catalog.itineraries.any { it.destination == "BIdebieta" })
        assertTrue(catalog.lines.any { "BIdebieta" in it.destinations })
        assertTrue(catalog.itineraries.any { it.destination == "BentaBerri-Berio-Añorga-Belartza" })
        assertTrue(catalog.stops.any { it.desc == "Errondo -J.M. Salaberria" })
        assertTrue(catalog.stops.any { it.desc == "Estaciones- Renfe- Bus- Geltokiak" })
        assertTrue(catalog.stops.any { it.desc == "Askatasuna  21" })

        // Mostrar un nombre nunca muta el modelo y difiere del valor crudo que usa el cotejo.
        val rawBenta = "BentaBerri-Berio-Añorga-Belartza"
        val shownBenta = displayDestination(rawBenta)
        assertEquals("Benta Berri-Berio-Añorga-Belartza", shownBenta)
        assertTrue(destinationsMatch(rawBenta, rawBenta))
        assertFalse(destinationsMatch(rawBenta, shownBenta))

        val rawSanRoque = "SanRoque"
        val shownSanRoque = displayDestination(rawSanRoque)
        assertEquals("San Roque", shownSanRoque)
        assertTrue(destinationsMatch(rawSanRoque, rawSanRoque))
        assertFalse(destinationsMatch(rawSanRoque, shownSanRoque))

        val arrivals = listOf(
            Arrival("36", "44", rawSanRoque, 5, "18:43", ArrivalSource.LIVE, 0L, null),
            Arrival("5", "1", rawBenta, 7, "18:45", ArrivalSource.LIVE, 0L, null),
        )
        assertNotNull(findMatchingArrival(arrivals, "36", rawSanRoque, 10, 0L))
        assertNull(findMatchingArrival(arrivals, "36", shownSanRoque, 10, 0L))
        assertNotNull(findMatchingArrival(arrivals, "5", rawBenta, 10, 0L))
        assertNull(findMatchingArrival(arrivals, "5", shownBenta, 10, 0L))
    }

    /**
     * Comprueba que al quitar espacios ambos textos tienen exactamente los mismos caracteres,
     * salvo la segunda mayúscula de una palabra tipo `BIdebieta` pasada a minúscula, y que
     * todo espacio nuevo proviene de un guion/raya asimétrico o de una transición minúscula→Mayúscula.
     */
    private fun assertOnlyAllowedTransformations(raw: String, displayed: String) {
        val rawCompact = raw.filterNot { it.isWhitespace() }
        val displayedCompact = displayed.filterNot { it.isWhitespace() }
        assertEquals(
            "Cambió el número de caracteres no blancos para «$raw» → «$displayed»",
            rawCompact.length,
            displayedCompact.length,
        )

        // Recorrido alineado entre `raw` colapsado y `displayed`:
        // - todo espacio nuevo debe provenir de regla 2 (guion/raya asimétrico) o regla 3 (minúscula→Mayúscula);
        // - todo carácter cambiado debe ser la 2ª mayúscula inicial de una palabra tipo `BIdebieta` (regla 4).
        val rawCollapsed = raw.trim().replace(Regex("\\s+"), " ")
        var ri = 0
        var di = 0
        while (ri < rawCollapsed.length && di < displayed.length) {
            val rc = rawCollapsed[ri]
            val dc = displayed[di]
            if (dc == ' ' && rc != ' ') {
                val prevDisplayed = displayed.getOrNull(di - 1)
                val nextDisplayed = displayed.getOrNull(di + 1)
                val fromJoinedWord = prevDisplayed != null && prevDisplayed.isLetter() && prevDisplayed.isLowerCase() &&
                    nextDisplayed != null && nextDisplayed.isLetter() && nextDisplayed.isUpperCase()
                val fromDash = prevDisplayed == '-' || prevDisplayed == '\u2013' ||
                    nextDisplayed == '-' || nextDisplayed == '\u2013'
                assertTrue(
                    "Espacio insertado sin motivo en «$raw» → «$displayed» (pos $di)",
                    fromJoinedWord || fromDash,
                )
                di++
            } else {
                if (rc != dc) {
                    val prev = displayed.getOrNull(di - 1)
                    val prevPrev = displayed.getOrNull(di - 2)
                    val next = displayed.getOrNull(di + 1)
                    val isSecondLeadingUpper =
                        prev != null && prev.isLetter() && prev.isUpperCase() &&
                            (prevPrev == null || !prevPrev.isLetter()) &&
                            rc.isLetter() && rc.isUpperCase() &&
                            dc == rc.lowercaseChar() &&
                            next != null && next.isLetter() && next.isLowerCase()
                    assertTrue(
                        "Cambio de carácter no permitido en «$raw» → «$displayed» (pos $di): '$rc' → '$dc'",
                        isSecondLeadingUpper,
                    )
                }
                ri++
                di++
            }
        }
        assertEquals("Longitud restante inesperada en «$raw» → «$displayed»", rawCollapsed.length, ri)
        assertEquals("Cola inesperada en «$raw» → «$displayed»", displayed.length, di)
    }
}
