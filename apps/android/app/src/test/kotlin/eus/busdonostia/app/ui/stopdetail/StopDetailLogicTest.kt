package eus.busdonostia.app.ui.stopdetail

import eus.busdonostia.app.TestData
import eus.busdonostia.app.data.live.StopFeeds
import eus.busdonostia.app.domain.AlertRule
import eus.busdonostia.app.domain.AlertsConfig
import eus.busdonostia.app.domain.Arrival
import eus.busdonostia.app.domain.ArrivalDisplayConfig
import eus.busdonostia.app.domain.ArrivalRow
import eus.busdonostia.app.domain.ArrivalSource
import eus.busdonostia.app.domain.StopFeed
import eus.busdonostia.app.domain.StopFeedStatus
import eus.busdonostia.app.domain.UNKNOWN_DESTINATION
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Lógica pura del detalle de parada (Sprint 9 · P1-5). */
class StopDetailLogicTest {
    private val catalog = TestData.catalog
    private val catalogReady = Result.success(catalog)
    private val nowMs = 1_700_000_000_000L

    @Test
    fun filtrosSeOcultanConCeroOUnaLineaYSeMuestranConDosOMas() {
        assertFalse(shouldShowLineFilters(emptyList()))
        assertFalse(shouldShowLineFilters(listOf("28")))
        assertTrue(shouldShowLineFilters(listOf("28", "5")))
        assertTrue(shouldShowLineFilters(listOf("5", "26", "28", "B4")))
    }

    @Test
    fun enfasisDeColorSoloEnCincoMinutosOMenosYRespetaConfig() {
        val defaultCfg = ArrivalDisplayConfig()
        assertTrue(isEmphasizedArrival(0, defaultCfg))
        assertTrue(isEmphasizedArrival(1, defaultCfg))
        assertTrue(isEmphasizedArrival(4, defaultCfg))
        assertTrue(isEmphasizedArrival(5, defaultCfg))
        assertFalse(isEmphasizedArrival(6, defaultCfg))
        assertFalse(isEmphasizedArrival(12, defaultCfg))
        assertFalse(isEmphasizedArrival(60, defaultCfg))

        val customCfg = ArrivalDisplayConfig(arrivingMaxMin = 1, actionableMin = 7)
        assertTrue(isEmphasizedArrival(7, customCfg))
        assertFalse(isEmphasizedArrival(8, customCfg))
    }

    @Test
    fun pildoraDeAvisoActivoVaEnPrimeraFilaCompatibleYSeOmiteSiNingunaCoincide() {
        val alert5Benta = AlertRule("a-5", "1281", "Boulevard", "5", "Benta Berri", 12, true, nowMs)
        val alertB4Any = AlertRule("a-b4", "1281", "Boulevard", "B4", null, 8, true, nowMs)
        val alertBlank = alertB4Any.copy(destination = "   ")
        val alertUnknown = alertB4Any.copy(destination = UNKNOWN_DESTINATION)

        assertEquals("Benta Berri", alertFilterDestination(alert5Benta))
        assertNull(alertFilterDestination(alertB4Any))
        assertNull(alertFilterDestination(alertBlank))
        assertNull(alertFilterDestination(alertUnknown))

        // Sentido contrario primero (`Boulevard`), después coincidencia (`Benta Berri`), después segunda coincidencia.
        val rowsOppositeFirst = listOf(
            ArrivalRow("r1", arrival("5", "Boulevard", 3), 3),
            ArrivalRow("r2", arrival("5", "Benta Berri", 7), 7),
            ArrivalRow("r3", arrival("5", "Benta Berri", 14), 14),
            ArrivalRow("r4", arrival("b4", "Amara", 9), 9),
            ArrivalRow("r5", arrival("B4", "Amara", 25), 25),
        )
        assertEquals(
            setOf("r2", "r4"),
            activeAlertPillRowKeys(rowsOppositeFirst, mapOf("5" to alert5Benta, "B4" to alertB4Any)),
        )

        // Sin ninguna fila compatible con el destino del aviso: no coloca píldora engañosa.
        val rowsNoMatch = listOf(
            ArrivalRow("r1", arrival("5", "Boulevard", 3), 3),
            ArrivalRow("r2", arrival("5", "Errotaburu", 10), 10),
        )
        assertEquals(emptySet<String>(), activeAlertPillRowKeys(rowsNoMatch, mapOf("5" to alert5Benta)))

        // activeAlertForArrival solo empareja destino exacto normalizado o Any/marcador heredado.
        val activeMap = mapOf("5" to alert5Benta, "B4" to alertB4Any)
        assertEquals("a-5", activeAlertForArrival(activeMap, arrival("5", "Benta Berri", 7))?.id)
        assertEquals("a-5", activeAlertForArrival(activeMap, arrival("5", "benta  berri", 7))?.id)
        assertNull(activeAlertForArrival(activeMap, arrival("5", "Boulevard", 3)))
        assertEquals("a-b4", activeAlertForArrival(activeMap, arrival("b4", "Amara", 9))?.id)
        assertEquals("a-b4", activeAlertForArrival(mapOf("B4" to alertUnknown), arrival("B4", "Amara", 9))?.id)
        assertEquals("a-b4", activeAlertForArrival(mapOf("B4" to alertBlank), arrival("B4", "Amara", 9))?.id)
        assertNull(activeAlertForArrival(activeMap, arrival("28", "Ospitaleak", 5)))

        // La estimación a pie sigue evaluando la primera llegada de cada sentido.
        assertEquals(setOf("r1", "r2", "r4"), firstRowKeysByDirection(rowsOppositeFirst))
    }

    @Test
    fun busquedaDeSiguienteAlineaNormalizacionConDistintoCaseYExcluyeDistintoSentido() {
        val rFirst = ArrivalRow("r1", arrival("b4", "Amara", 2), 2)
        val rOtherDir = ArrivalRow("r2", arrival("B4", "Errotaburu", 10), 10)
        val rSameDirUpper = ArrivalRow("r3", arrival("B4", "Amara", 14), 14)
        val rOtherLine = ArrivalRow("r4", arrival("5", "Amara", 3), 3)
        val rows = listOf(rFirst, rOtherDir, rSameDirUpper, rOtherLine)

        assertEquals(setOf("r1", "r2", "r4"), firstRowKeysByDirection(rows))

        val displays = buildArrivalRowDisplays(rows)
        // Mismo sentido con distinto case (`b4` → `B4`, mismo destino): encuentra «sig.» y objetivo de aviso, saltando otro sentido.
        assertEquals(rSameDirUpper, displays[0].next)
        assertEquals(rSameDirUpper, displays[0].target)
        // Distinto sentido (`Errotaburu`): no empareja con `Amara`.
        assertNull(displays[1].next)
        assertEquals(rOtherDir, displays[1].target)
        // Segunda llegada del mismo sentido y línea distinta sin siguiente.
        assertNull(displays[2].next)
        assertEquals(rSameDirUpper, displays[2].target)
        assertNull(displays[3].next)
        assertNull(displays[3].target)
    }

    @Test
    fun activeAlertsByLineIncluyeSoloAvisosActivosDeEstaParadaYNormalizaLinea() {
        val stop28 = catalog.stops.first { "28" in it.lines }
        val feed = StopFeed(
            status = StopFeedStatus.OK,
            arrivals = listOf(
                Arrival("28", "32", "BentaBerri-Berio-Añorga-Belartza", 10, "10:20", ArrivalSource.LIVE, nowMs, null),
            ),
            notice = null,
            fetchedAtMs = nowMs,
            stopName = stop28.desc,
        )
        val alertsCfg = AlertsConfig(expirationDays = 7)
        val activeInternalId = AlertRule(
            id = "a-28",
            stopId = stop28.cod,
            stopName = stop28.desc,
            lineId = "32", // alias interno de 28
            destination = "BentaBerri-Berio-Añorga-Belartza",
            minutesAhead = 8,
            active = true,
            createdAtMs = nowMs - 60_000L,
        )
        val paused = AlertRule(
            id = "a-paused",
            stopId = stop28.cod,
            stopName = stop28.desc,
            lineId = "5",
            minutesAhead = 5,
            active = false,
            createdAtMs = nowMs - 60_000L,
        )
        val expired = AlertRule(
            id = "a-expired",
            stopId = stop28.cod,
            stopName = stop28.desc,
            lineId = "26",
            minutesAhead = 5,
            active = true,
            createdAtMs = nowMs - 8L * 86_400_000L,
        )
        val otherStop = AlertRule(
            id = "a-other",
            stopId = "otra-parada",
            stopName = "Otra",
            lineId = "28",
            minutesAhead = 5,
            active = true,
            createdAtMs = nowMs - 60_000L,
        )

        val state = stopDetailUiState(
            stopId = stop28.cod,
            catalogResult = catalogReady,
            entry = StopFeeds(latest = feed, lastValid = feed),
            nowMs = nowMs,
            alertsConfig = alertsCfg,
            alerts = listOf(activeInternalId, paused, expired, otherStop),
        )

        assertEquals(setOf("28"), state.activeAlertsByLine.keys)
        assertEquals("a-28", activeAlertForLine(state.activeAlertsByLine, "28")?.id)
        assertEquals(8, activeAlertForLine(state.activeAlertsByLine, "28")?.minutesAhead)
        assertNull(activeAlertForLine(state.activeAlertsByLine, "5"))
        assertNull(activeAlertForLine(state.activeAlertsByLine, "26"))
        // Conserva nombre y destino crudos en el estado (la normalización es solo de presentación).
        assertEquals(stop28.desc, state.name)
        assertEquals("BentaBerri-Berio-Añorga-Belartza", state.rows.single().arrival.destination)
    }

    private fun arrival(lineId: String, destination: String, minutes: Int) = Arrival(
        lineId = lineId,
        internalLineId = lineId,
        destination = destination,
        minutesAtFetch = minutes,
        clockTime = null,
        source = ArrivalSource.LIVE,
        fetchedAtMs = nowMs,
        colorArgb = null,
    )
}
