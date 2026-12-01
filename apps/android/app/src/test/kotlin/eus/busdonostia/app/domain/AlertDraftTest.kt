package eus.busdonostia.app.domain

import eus.busdonostia.app.TestData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** A06: validación, dedup `(stopId, lineId)` y switch. */
class AlertDraftTest {
    private val base = AlertDraft(stopId = "340", stopName = "Pío Baroja 10", lineId = "5", minutesAhead = 5)

    @Test
    fun sliderRespetaTramosDeConfiguracion() {
        val config = AlertsConfig(
            sliderFineMaxMinutes = 4,
            sliderCoarseStartMinutes = 6,
            sliderCoarseStepMinutes = 3,
        )
        assertEquals(listOf(2, 3, 4, 6, 9, 12, 13), alertSliderSteps(2..13, config))
    }

    @Test
    fun onceValidoYFaltaParadaLineaOAntelacion() {
        assertEquals(emptyList<DraftError>(), validateDraft(base))
        assertEquals(emptyList<DraftError>(), validateDraft(base.copy(minutesAhead = 60)))
        assertEquals(listOf(DraftError.NO_STOP, DraftError.NO_LINE), validateDraft(AlertDraft()))
        assertEquals(listOf(DraftError.MINUTES_OUT_OF_RANGE), validateDraft(base.copy(minutesAhead = 0)))
        assertEquals(listOf(DraftError.MINUTES_OUT_OF_RANGE), validateDraft(base.copy(minutesAhead = 61)))
        assertEquals(
            listOf(DraftError.MINUTES_OUT_OF_RANGE),
            validateDraft(base.copy(minutesAhead = 31), AlertsConfig(maxMinutesAhead = 30)),
        )
    }

    @Test
    fun sliderPorTramosTiene24PosicionesYConversionIdaYVueltaExacta() {
        val steps = alertSliderSteps(1..60)
        assertEquals(24, steps.size)
        assertEquals(
            listOf(1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 20, 25, 30, 35, 40, 45, 50, 55, 60),
            steps,
        )
        for (pos in steps.indices) {
            val minutes = sliderPositionToMinutes(pos, steps)
            assertEquals("Ida y vuelta posición $pos", pos, minutesToSliderPosition(minutes, steps))
        }
        // Bordes y fuera de rango
        assertEquals(1, sliderPositionToMinutes(-5, steps))
        assertEquals(60, sliderPositionToMinutes(99, steps))
        assertEquals(0, minutesToSliderPosition(0, steps))
        assertEquals(23, minutesToSliderPosition(100, steps))
        // Intermedios en el tramo de 5 en 5
        assertEquals(14, minutesToSliderPosition(17, steps)) // 17 -> 15
        assertEquals(15, minutesToSliderPosition(18, steps)) // 18 -> 20
        // Fracción inactiva >= ETA
        assertEquals(null, sliderEtaInactiveStartFraction(null, steps))
        assertEquals(0f, sliderEtaInactiveStartFraction(1, steps)!!, 0.0001f)
        assertEquals(9f / 23f, sliderEtaInactiveStartFraction(10, steps)!!, 0.0001f)
        assertEquals(15f / 23f, sliderEtaInactiveStartFraction(18, steps)!!, 0.0001f)
        assertEquals(null, sliderEtaInactiveStartFraction(61, steps))
    }

    @Test
    fun previsionDeDisparoUsaRelojDelMovilConDesfaseDe6HorasSinFalsoAhora() {
        val fetchedAtMs = 1_700_000_000_000L
        val nowMs = fetchedAtMs + 60_000L // +1 min desde el fetch -> quedan 14 min
        // Hora Dbus desplazada +6 h y -6 h: nunca debe producir ImmediateOnSave si quedan 14 min y antelación = 5.
        val plus6h = Arrival("28", "32", "Ospitaleak", 15, "05:28", ArrivalSource.LIVE, fetchedAtMs, null)
        val minus6h = plus6h.copy(clockTime = "17:28")

        for (arrival in listOf(plus6h, minus6h)) {
            val preview = computeAlertTriggerPreview(arrival, minutesAhead = 5, nowMs = nowMs)
            assertTrue("Con desfase ±6 h debe seguir siendo Scheduled: $preview", preview is AlertTriggerPreview.Scheduled)
            val scheduled = preview as AlertTriggerPreview.Scheduled
            assertEquals(fetchedAtMs + 10 * 60_000L, scheduled.triggerAtMs)
            assertEquals(9, scheduled.waitMinutes)
            assertEquals(14, scheduled.remainingMin)
        }

        // Límites: antelación == ETA y antelación > ETA -> ImmediateOnSave («Sonará al guardar»).
        assertEquals(
            AlertTriggerPreview.ImmediateOnSave(remainingMin = 14),
            computeAlertTriggerPreview(plus6h, minutesAhead = 14, nowMs = nowMs),
        )
        assertEquals(
            AlertTriggerPreview.ImmediateOnSave(remainingMin = 14),
            computeAlertTriggerPreview(plus6h, minutesAhead = 20, nowMs = nowMs),
        )

        // Sin llegada -> NoEta.
        assertEquals(AlertTriggerPreview.NoEta, computeAlertTriggerPreview(null, minutesAhead = 5, nowMs = nowMs))
    }

    @Test
    fun disparoTardioDeBateriaRespetaLimitesYExcluyeInmediatoPrevisto() {
        val cfg1 = AlertsConfig(batteryLateTriggerMinMinutes = 1)
        // Por debajo del límite (0 min de retraso): no reactiva
        assertEquals(false, isLateBatteryTrigger(minutesAhead = 5, remainingAtTriggerMinutes = 5, expectedImmediateOnSave = false, config = cfg1))
        // Exactamente en el límite (1 min menos de antelación): reactiva
        assertEquals(true, isLateBatteryTrigger(minutesAhead = 5, remainingAtTriggerMinutes = 4, expectedImmediateOnSave = false, config = cfg1))
        // Por encima del límite (2 min menos): reactiva
        assertEquals(true, isLateBatteryTrigger(minutesAhead = 5, remainingAtTriggerMinutes = 3, expectedImmediateOnSave = false, config = cfg1))
        // Inmediato previsto («Sonará al guardar»): excluido aunque remaining sea mucho menor que minutesAhead
        assertEquals(false, isLateBatteryTrigger(minutesAhead = 10, remainingAtTriggerMinutes = 2, expectedImmediateOnSave = true, config = cfg1))

        // Umbral personalizado (2 min)
        val cfg2 = AlertsConfig(batteryLateTriggerMinMinutes = 2)
        assertEquals(false, isLateBatteryTrigger(minutesAhead = 5, remainingAtTriggerMinutes = 4, expectedImmediateOnSave = false, config = cfg2))
        assertEquals(true, isLateBatteryTrigger(minutesAhead = 5, remainingAtTriggerMinutes = 3, expectedImmediateOnSave = false, config = cfg2))
        assertEquals(true, isLateBatteryTrigger(minutesAhead = 5, remainingAtTriggerMinutes = 1, expectedImmediateOnSave = false, config = cfg2))
    }

    @Test
    fun destinosSinDuplicadosYConElElegido() {
        assertEquals(listOf("Amara", "Ospitaleak"), destinationChoices(listOf("Amara", "Ospitaleak"), null))
        // Deduplica con el emparejador normalizado y conserva la grafía guardada/elegida.
        assertEquals(listOf("AMARA", "Ospitaleak"), destinationChoices(listOf("Amara", "Ospitaleak"), "AMARA"))
        assertEquals(
            listOf("Amara-Altza", "Ospitaleak"),
            destinationChoices(listOf("Amara - Altza", "Ospitaleak"), "Amara-Altza"),
        )
        // El guardado en edición offline o precargado desde una llegada real sigue siendo elegible.
        assertEquals(listOf("Amara", "Igara"), destinationChoices(listOf("Amara", "amara"), "Igara"))
        assertEquals(listOf("Ospitaleak"), destinationChoices(emptyList(), "Ospitaleak"))
        // Blancos y marcador heredado (`Servicio programado`) nunca aparecen como chips nominales.
        assertEquals(
            listOf("Amara"),
            destinationChoices(listOf("Amara", "   ", UNKNOWN_DESTINATION, "servicio  programado"), UNKNOWN_DESTINATION),
        )
        assertEquals(emptyList<String>(), destinationChoices(emptyList(), UNKNOWN_DESTINATION))
        assertEquals(emptyList<String>(), destinationChoices(emptyList(), "   "))
    }

    @Test
    fun guardarArmaElAviso() {
        val rule = base.copy(lineId = " b4 ").toRule("id", 1_000)
        assertEquals("B4", rule.lineId)
        assertEquals(1_000L, rule.createdAtMs)
        assertTrue(rule.active)
        assertEquals(base, base.toRule("x", 0).toDraft())
    }

    @Test
    fun modoDeAvisoIdaYVueltaYPlanSaveConservaModo() {
        // Default es NOTIFICATION
        assertEquals(AlertMode.NOTIFICATION, AlertDraft().mode)
        assertEquals(AlertMode.NOTIFICATION, base.toRule("id", 1_000).mode)

        // Draft -> rule -> draft conserva ALARM
        val alarmDraft = base.copy(mode = AlertMode.ALARM)
        val alarmRule = alarmDraft.toRule("id", 1_000)
        assertEquals(AlertMode.ALARM, alarmRule.mode)
        assertEquals(alarmDraft, alarmRule.toDraft())

        // planSave conserva modo del borrador (nuevo, editando y conflicto confirmado)
        val existingNotif = base.toRule("old", 0).copy(mode = AlertMode.NOTIFICATION)
        val planNew = planSave(alarmDraft, null, null, false, "new", 5) as SavePlan.Write
        assertEquals(AlertMode.ALARM, planNew.rule.mode)

        val planEdit = planSave(alarmDraft, "old", null, false, "new", 5) as SavePlan.Write
        assertEquals(AlertMode.ALARM, planEdit.rule.mode)

        val planConfirmed = planSave(alarmDraft, null, existingNotif, true, "new", 5) as SavePlan.Write
        assertEquals(AlertMode.ALARM, planConfirmed.rule.mode)

        val planNeedsConf = planSave(alarmDraft, null, existingNotif, false, "new", 5)
        assertEquals(SavePlan.NeedsConfirmation(existingNotif), planNeedsConf)
    }

    @Test
    fun setModeCambiaDraftYToRuleConservaAlarm() {
        // Función pura compartida que invoca AlertEditViewModel.setMode
        val draft = base.withMode(AlertMode.NOTIFICATION)
        assertEquals(AlertMode.NOTIFICATION, draft.mode)

        val updated = draft.withMode(AlertMode.ALARM)
        assertEquals(AlertMode.ALARM, updated.mode)

        val rule = updated.toRule("rule-1", 1_000L)
        assertEquals(AlertMode.ALARM, rule.mode)

        val reverted = updated.withMode(AlertMode.NOTIFICATION)
        assertEquals(AlertMode.NOTIFICATION, reverted.mode)
        assertEquals(AlertMode.NOTIFICATION, reverted.toRule("rule-2", 1_000L).mode)
    }

    @Test
    fun editarAvisoConModoAlarmCargaSelectorEnAlarm() {
        // Al editar un aviso con AlertMode.ALARM, toDraft() carga el modo en el selector
        val rule = base.toRule("rule-1", 1_000L).copy(mode = AlertMode.ALARM)
        val draft = rule.toDraft()
        assertEquals(AlertMode.ALARM, draft.mode)
    }

    @Test
    fun nombreDesconocidoNuncaEsElCodigoDeParada() {
        assertEquals("", base.copy(stopName = null).toRule("id", 1_000).stopName)
        assertEquals("", base.copy(stopName = "   ").toRule("id", 1_000).stopName)
        assertEquals("Pío Baroja 10", base.toRule("id", 1_000).stopName)
    }

    @Test
    fun planSaveRespetaMaxMinutesAheadPersonalizado() {
        val customConfig = AlertsConfig(maxMinutesAhead = 45)
        val draft = base.copy(minutesAhead = 45)
        val plan = planSave(draft, null, null, false, "new-id", 1_000L, customConfig) as SavePlan.Write
        assertEquals(45, plan.rule.minutesAhead)
    }

    @Test
    fun dedupPorParadaYLinea() {
        val existing = base.toRule("old", 0)
        // Nuevo sin conflicto → insertar.
        assertEquals(SavePlan.Write(base.toRule("new", 5), insert = true), planSave(base, null, null, false, "new", 5))
        // Nuevo con conflicto → preguntar; confirmado → se escribe sobre el existente (mismo id).
        assertEquals(SavePlan.NeedsConfirmation(existing), planSave(base, null, existing, false, "new", 5))
        assertEquals(SavePlan.Write(base.toRule("old", 5), insert = false), planSave(base, null, existing, true, "new", 5))
        // Editar el propio aviso no es conflicto.
        assertEquals(SavePlan.Write(base.toRule("old", 5), insert = false), planSave(base, "old", existing, false, "new", 5))
        // Editar otro aviso hasta chocar con uno existente: confirmado, queda uno solo.
        assertEquals(SavePlan.NeedsConfirmation(existing), planSave(base, "other", existing, false, "new", 5))
        assertEquals(
            SavePlan.Write(base.toRule("old", 5), insert = false, deleteId = "other"),
            planSave(base, "other", existing, true, "new", 5),
        )
    }

    @Test
    fun switchPausaYReactiva() {
        val paused = base.toRule("a", 0).copy(active = false)
        // Reactivar (pausado o caducado) lo vuelve a armar desde ahora.
        assertEquals(paused.copy(active = true, createdAtMs = 99), paused.withActive(true, 99))
        assertEquals(paused.copy(active = false), paused.withActive(false, 99))
    }

    @Test
    fun destinosSoloUsanCabecerasVivasObservadasNuncaCadenasDelCatalogo() {
        val catalog = TestData.catalog

        // Ubarburu 54 (445) y Ubarburu 44 (444), línea 26: el catálogo tiene itinerarios, pero sin vivo -> vacío.
        assertEquals(emptyList<String>(), lineDestinationsAtStop(catalog, "445", "26", emptyList()))
        assertEquals(emptyList<String>(), lineDestinationsAtStop(catalog, "444", "26", emptyList()))
        val ubarburuLive = listOf(
            Arrival("26", "26", "Martutene", 4, null, ArrivalSource.LIVE, 0, null),
            Arrival("26", "26", "Boulevard", 12, null, ArrivalSource.SCHEDULED, 0, null),
            Arrival("26", "26", UNKNOWN_DESTINATION, 20, null, ArrivalSource.SCHEDULED, 0, null),
            Arrival("26", "26", "   ", 25, null, ArrivalSource.SCHEDULED, 0, null),
            Arrival("5", "5", "Benta Berri", 3, null, ArrivalSource.LIVE, 0, null),
        )
        assertEquals(
            listOf("Martutene", "Boulevard"),
            lineDestinationsAtStop(catalog, "445", "26", ubarburuLive),
        )

        // Rodil 91 (516), línea 37: sin vivo no ofrece las cadenas largas del catálogo.
        assertEquals(emptyList<String>(), lineDestinationsAtStop(catalog, "516", "37", emptyList()))
        val rodilLive = listOf(
            Arrival("37", "37", "Zorroaga", 8, null, ArrivalSource.SCHEDULED, 0, null),
        )
        assertEquals(listOf("Zorroaga"), lineDestinationsAtStop(catalog, "516", "37", rodilLive))

        // Variantes exactas de Altza se mantienen distintas; equivalentes por separador/espacio se deduplican.
        val stop13 = catalog.itineraries.first { it.lineCod == "13" && it.stops.isNotEmpty() }.stops.first()
        val altzaLive = listOf(
            Arrival("13", "13", "Altza", 3, null, ArrivalSource.LIVE, 0, null),
            Arrival("13", "13", "Buenavista - Altza", 7, null, ArrivalSource.LIVE, 0, null),
            Arrival("13", "13", "Buenavista-Altza", 11, null, ArrivalSource.SCHEDULED, 0, null),
            Arrival("13", "13", "Bidebieta - Altza", 15, null, ArrivalSource.LIVE, 0, null),
            Arrival("13", "13", "Bidebieta - Buenavista - Altza", 22, null, ArrivalSource.SCHEDULED, 0, null),
        )
        assertEquals(
            listOf("Altza", "Buenavista - Altza", "Bidebieta - Altza", "Bidebieta - Buenavista - Altza"),
            lineDestinationsAtStop(catalog, stop13, "13", altzaLive),
        )

        // Alias interno `32` como entrada de usuario en parada `1` traduce a línea pública `28`;
        // la llegada ya lleva el código público canónico `28` (con id interno `32`).
        val live28 = Arrival("28", "32", "Ospitaleak", 5, null, ArrivalSource.LIVE, 0, null)
        assertEquals(listOf("Ospitaleak"), lineDestinationsAtStop(catalog, "1", "28", listOf(live28)))
        assertEquals(listOf("Ospitaleak"), lineDestinationsAtStop(catalog, "1", "32", listOf(live28)))
    }

    @Test
    fun destinosNoReinterpretanCodigoPublicoDeLlegadaComoAliasInterno() {
        val catalog = TestData.catalog
        // Parada 1 (Boulevard 9): pasa la línea 28 (id interno 32), pero no la línea pública 32 (id interno 38).
        val live32Puio = Arrival("32", "38", "Puio", 6, null, ArrivalSource.LIVE, 0, null)
        val live28Ospitaleak = Arrival("28", "32", "Ospitaleak", 5, null, ArrivalSource.LIVE, 0, null)

        // Colisión 32 pública vs alias interno 32 de línea 28: nunca ofrece "Puio" para la 28,
        // coherente con findMatchingArrival del motor.
        assertEquals(emptyList<String>(), lineDestinationsAtStop(catalog, "1", "28", listOf(live32Puio)))
        assertEquals(null, findMatchingArrival(listOf(live32Puio), "28", "Puio", minutesAhead = 10, nowMs = 0))

        // Mezcladas ambas llegadas en Boulevard 9: solo ofrece "Ospitaleak" tanto pidiendo "28" como el alias "32".
        assertEquals(
            listOf("Ospitaleak"),
            lineDestinationsAtStop(catalog, "1", "28", listOf(live32Puio, live28Ospitaleak)),
        )
        assertEquals(
            listOf("Ospitaleak"),
            lineDestinationsAtStop(catalog, "1", "32", listOf(live32Puio, live28Ospitaleak)),
        )
        assertEquals(
            live28Ospitaleak,
            findMatchingArrival(listOf(live32Puio, live28Ospitaleak), "28", "Ospitaleak", minutesAhead = 10, nowMs = 0),
        )

        // Línea pública legítima 32 en su propia parada (p. ej. 636): acepta código público "32" y alias interno "38".
        val stop32 = catalog.stops.first { "32" in it.lines }.cod
        assertEquals(listOf("Puio"), lineDestinationsAtStop(catalog, stop32, "32", listOf(live32Puio)))
        assertEquals(listOf("Puio"), lineDestinationsAtStop(catalog, stop32, "38", listOf(live32Puio)))
        assertEquals(
            live32Puio,
            findMatchingArrival(listOf(live32Puio), "32", "Puio", minutesAhead = 10, nowMs = 0),
        )
    }
}
