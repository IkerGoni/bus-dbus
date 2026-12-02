package eus.busdonostia.app.domain

import eus.busdonostia.app.TestData
import eus.busdonostia.app.data.catalog.parseCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** Normalización visual de nombres de paradas y destinos (`displayDestination`). */
class DisplayNamesTest {

    // ── Regla 1: trim y colapsar solo espacios ASCII y tabulaciones ──

    @Test
    fun regla1RecortaYColapsaEspaciosAsciiYTabulaciones() {
        assertEquals("", displayDestination(""))
        assertEquals("", displayDestination("   \t\n  "))
        assertEquals("Boulevard 9", displayDestination("  Boulevard 9  "))
        assertEquals("Askatasuna 21", displayDestination("Askatasuna  21"))
        assertEquals("Lugaritz - Euskotren", displayDestination("Lugaritz -  Euskotren"))
        assertEquals("Urbieta 12", displayDestination("Urbieta 12 "))
        assertEquals("Amara Ospitaleak", displayDestination("\tAmara\t\t  Ospitaleak\n"))
    }

    @Test
    fun regla1ConservaEspacioInseparableYSaltosDeLineaInteriores() {
        assertEquals("A\u00A0B", displayDestination("A\u00A0B"))
        assertEquals("Boulevard\u00A09", displayDestination("  Boulevard\u00A09  "))
        assertEquals("Gros\nAltza", displayDestination("Gros\nAltza"))
        assertEquals("Gros \n Altza", displayDestination("  Gros  \n\tAltza  "))
    }

    // ── Regla 2: guiones (-) y rayas (–) ──

    @Test
    fun regla2RespetaGuionesCanonicosYCorrigeAsimetricos() {
        // Formas canónicas intactas: A-B y A - B.
        assertEquals("Loiola-Topo", displayDestination("Loiola-Topo"))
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

    @Test
    fun regla3SeparaAcentosPrecompuestosYDescompuestosConservandoCaracteres() {
        // Precompuesto (NFC): é = U+00E9.
        assertEquals("José Berri", displayDestination("JoséBerri"))

        // Descompuesto (NFD): e + U+0301; debe separar y conservar la grafía original sin pasar a NFC.
        val decomposedInput = "Jose\u0301Berri"
        val decomposedExpected = "Jose\u0301 Berri"
        val decomposedActual = displayDestination(decomposedInput)
        assertEquals(decomposedExpected, decomposedActual)
        assertTrue(decomposedActual.contains('\u0301'))
        assertFalse(decomposedActual.contains('\u00E9'))

        // Otros casos con marcas combinantes.
        assertEquals("San A\u0301ngel", displayDestination("SanA\u0301ngel"))
        assertEquals("An\u0303a Berri", displayDestination("An\u0303aBerri"))
        assertEquals(decomposedExpected, displayDestination(decomposedActual))
    }

    // ── Regla 4: dos mayúsculas iniciales seguidas de minúsculas ──

    @Test
    fun regla4CorrigeDosMayusculasInicialesYRespetaSiglas() {
        assertEquals("Bidebieta", displayDestination("BIdebieta"))
        assertEquals("Bidebieta-Altza", displayDestination("BIdebieta-Altza"))
        assertEquals("Benta Berri", displayDestination("BEntaBerri"))
        assertEquals("Bídebieta", displayDestination("BÍdebieta"))
        assertEquals("Bi\u0301debieta", displayDestination("BI\u0301debieta"))
        assertEquals("Óriba", displayDestination("ÓRiba"))
        assertEquals("O\u0301riba", displayDestination("O\u0301Riba"))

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
            "A\u00A0B",
            "Gros\nAltza",
            "SanRoque",
            "JoséBerri",
            "Jose\u0301Berri",
            "BentaBerri",
            "BentaBerri-Berio-Añorga-Belartza",
            "BIdebieta",
            "BI\u0301debieta",
            "BEntaBerri",
            "Errondo -J.M. Salaberria",
            "Estaciones- Renfe- Bus- Geltokiak",
            "Amara-Intxaurrondo-Altza",
            "Errondo-Puio",
            "Loiola-Topo",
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

    // ── Comprobación estricta de invariantes sobre guiones canónicos ──

    @Test
    fun comprobacionDeInvariantesRechazaEspaciosIndebidosEnGuionPegado() {
        assertThrows(AssertionError::class.java) {
            assertOnlyAllowedTransformations("Loiola-Topo", "Loiola - Topo")
        }
        assertThrows(AssertionError::class.java) {
            assertOnlyAllowedTransformations("Loiola-Topo", "Loiola- Topo")
        }
        assertThrows(AssertionError::class.java) {
            assertOnlyAllowedTransformations("Loiola-Topo", "Loiola -Topo")
        }
        assertThrows(AssertionError::class.java) {
            assertOnlyAllowedTransformations("Loiola–Topo", "Loiola – Topo")
        }
        // Los casos válidos sí pasan la comprobación estricta.
        assertOnlyAllowedTransformations("Loiola-Topo", "Loiola-Topo")
        assertOnlyAllowedTransformations("Errondo -J.M. Salaberria", "Errondo - J.M. Salaberria")
        assertOnlyAllowedTransformations("Estaciones- Renfe- Bus- Geltokiak", "Estaciones - Renfe - Bus - Geltokiak")
        assertOnlyAllowedTransformations("Jose\u0301Berri", "Jose\u0301 Berri")
    }

    // ── Catálogo completo empaquetado (solo propiedades invariantes, sin fijar erratas) ──

    @Test
    fun catalogoCompletoIdempotenteYCambiosAcotados() {
        val catalog = TestData.catalog
        assertTrue(catalog.stops.isNotEmpty())
        assertTrue(catalog.itineraries.isNotEmpty())
        assertTrue(catalog.lines.isNotEmpty())

        // Instantánea de los datos crudos antes de normalizar para comprobar que nunca se alteran.
        val rawStopDescs = catalog.stops.map { it.desc }
        val rawStopDests = catalog.stops.map { it.destinations.toList() }
        val rawItineraryDests = catalog.itineraries.map { it.destination }
        val rawLineDests = catalog.lines.map { it.destinations.toList() }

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

            // 2. Sin espacios en extremos, sin tabulaciones, sin dobles espacios ni guiones asimétricos.
            assertEquals("Sin espacios en extremos para «$raw»", displayed.trim(), displayed)
            assertFalse("Espacio doble en «$displayed»", displayed.contains("  "))
            assertFalse("Tabulación en «$displayed»", displayed.contains('\t'))
            assertNoAsymmetricDashes(displayed)

            // 3. Ningún cambio fuera de espaciado, guiones asimétricos, palabras pegadas o 2ª mayúscula.
            assertOnlyAllowedTransformations(raw, displayed)

            if (displayed != raw) {
                changed += Triple(raw, displayed, origins)
            }
        }

        // 4. Los datos crudos del catálogo siguen intactos tras el recorrido.
        assertEquals(rawStopDescs, catalog.stops.map { it.desc })
        assertEquals(rawStopDests, catalog.stops.map { it.destinations })
        assertEquals(rawItineraryDests, catalog.itineraries.map { it.destination })
        assertEquals(rawLineDests, catalog.lines.map { it.destinations })

        // Tabla informativa de nombres cambiados (sin aserción sobre su cardinalidad).
        changed.sortBy { it.first }
        println("=== displayDestination: cambios en el catálogo (${changed.size} de ${originsByName.size} nombres únicos) ===")
        for ((before, after, origins) in changed) {
            println("  \"$before\" -> \"$after\"  [${origins.joinToString(", ")}]")
        }
    }

    // ── No se usa para cotejar: datos crudos intactos (ejemplos con literales) ──

    @Test
    fun noSeUsaParaCotejarYDatosCrudosSiguenIntactos() {
        // El parser del catálogo conserva las grafías crudas sin pasar por `displayDestination`.
        val syntheticCatalogJson = """
            {
              "schemaVersion": 1,
              "generatedAt": "2026-11-30T00:00:00Z",
              "source": "test",
              "attribution": "test",
              "coordinates": { "generatedAt": "2026-11-30T00:00:00Z", "source": "test", "attribution": "test" },
              "lines": [
                { "id": "1", "cod": "5", "destinations": ["BentaBerri-Berio-Añorga-Belartza", "BIdebieta"], "stops": ["1"] }
              ],
              "itineraries": [
                { "id": "10", "lineId": "1", "lineCod": "5", "destination": "BIdebieta", "stops": ["1"] },
                { "id": "11", "lineId": "1", "lineCod": "5", "destination": "BentaBerri-Berio-Añorga-Belartza", "stops": ["1"] }
              ],
              "stops": [
                { "cod": "1", "desc": "Askatasuna  21", "lines": ["5"], "destinations": ["BIdebieta"] },
                { "cod": "2", "desc": "Errondo -J.M. Salaberria", "lines": ["5"], "destinations": ["BentaBerri-Berio-Añorga-Belartza"] }
              ]
            }
        """.trimIndent()
        val parsed = parseCatalog(syntheticCatalogJson)
        assertEquals("Askatasuna  21", parsed.stops[0].desc)
        assertEquals("Errondo -J.M. Salaberria", parsed.stops[1].desc)
        assertEquals("BIdebieta", parsed.itineraries[0].destination)
        assertEquals("BentaBerri-Berio-Añorga-Belartza", parsed.itineraries[1].destination)
        assertEquals(listOf("BentaBerri-Berio-Añorga-Belartza", "BIdebieta"), parsed.lines[0].destinations)

        // El cotejo (`destinationsMatch` y `findMatchingArrival`) opera con el texto crudo, no con `displayDestination`.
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

    private fun Char.isDash(): Boolean = this == '-' || this == '\u2013'

    private fun Char.isMark(): Boolean =
        category == CharCategory.NON_SPACING_MARK ||
            category == CharCategory.COMBINING_SPACING_MARK ||
            category == CharCategory.ENCLOSING_MARK

    private fun assertNoAsymmetricDashes(text: String) {
        for (i in text.indices) {
            if (!text[i].isDash()) continue
            val prev = text.getOrNull(i - 1) ?: continue
            val next = text.getOrNull(i + 1) ?: continue
            if (prev.isDash() || next.isDash()) continue
            assertEquals(
                "Guion/raya asimétrico en salida «$text» (pos $i)",
                prev == ' ',
                next == ' ',
            )
        }
    }

    /**
     * Comprueba estrictamente que:
     * - Al quitar espacios ASCII y tabulaciones (tras `trim`), ambos textos conservan los mismos
     *   caracteres salvo la 2ª mayúscula inicial de una palabra tipo `BIdebieta` pasada a minúscula.
     * - Todo espacio nuevo en `displayed` proviene exclusivamente de un guion/raya **asimétrico**
     *   en `raw` (un guion pegado `A-B` nunca puede recibir espacios) o de una transición
     *   minúscula (+ marcas combinantes opcionales) → Mayúscula.
     */
    private fun assertOnlyAllowedTransformations(raw: String, displayed: String) {
        val rawCollapsed = raw.trim().replace(Regex("[ \\t]+"), " ")
        val rawCompact = rawCollapsed.filterNot { it == ' ' || it == '\t' }
        val displayedCompact = displayed.filterNot { it == ' ' || it == '\t' }
        assertEquals(
            "Cambió el número de caracteres no blancos para «$raw» → «$displayed»",
            rawCompact.length,
            displayedCompact.length,
        )

        var ri = 0
        var di = 0
        while (ri < rawCollapsed.length && di < displayed.length) {
            val rc = rawCollapsed[ri]
            val dc = displayed[di]
            if (dc == ' ' && rc != ' ') {
                // Regla 3: transición letra base minúscula (+ marcas combinantes) → letra mayúscula.
                var prevBaseIdx = ri - 1
                while (prevBaseIdx >= 0 && rawCollapsed[prevBaseIdx].isMark()) {
                    prevBaseIdx--
                }
                val prevBase = rawCollapsed.getOrNull(prevBaseIdx)
                val fromJoinedWord =
                    prevBase != null && prevBase.isLetter() && prevBase.isLowerCase() &&
                        rc.isLetter() && rc.isUpperCase()

                // Regla 2 (estricta): espacio antes de `A- B` o después de `A -B`; jamás en `A-B`.
                val beforeAsymmetricDash =
                    rc.isDash() &&
                        rawCollapsed.getOrNull(ri - 1)?.let { it != ' ' && !it.isDash() } == true &&
                        rawCollapsed.getOrNull(ri + 1) == ' '
                val afterAsymmetricDash =
                    rawCollapsed.getOrNull(ri - 1)?.isDash() == true &&
                        rawCollapsed.getOrNull(ri - 2) == ' ' &&
                        rc != ' ' && !rc.isDash()

                assertTrue(
                    "Espacio insertado sin motivo en «$raw» → «$displayed» (pos $di)",
                    fromJoinedWord || beforeAsymmetricDash || afterAsymmetricDash,
                )
                di++
            } else {
                if (rc != dc) {
                    var prevBaseIdx = di - 1
                    while (prevBaseIdx >= 0 && displayed[prevBaseIdx].isMark()) {
                        prevBaseIdx--
                    }
                    val prev = displayed.getOrNull(prevBaseIdx)
                    val prevPrev = displayed.getOrNull(prevBaseIdx - 1)
                    var nextBaseIdx = di + 1
                    while (nextBaseIdx < displayed.length && displayed[nextBaseIdx].isMark()) {
                        nextBaseIdx++
                    }
                    val next = displayed.getOrNull(nextBaseIdx)
                    val isSecondLeadingUpper =
                        prev != null && prev.isLetter() && prev.isUpperCase() &&
                            (prevPrev == null || (!prevPrev.isLetter() && !prevPrev.isMark())) &&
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
