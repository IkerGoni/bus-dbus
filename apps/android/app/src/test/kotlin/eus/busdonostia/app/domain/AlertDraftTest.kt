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
        assertEquals(listOf("Amara", "Ospitaleak"), destinationChoices(listOf("Amara", "Ospitaleak"), "AMARA"))
        // El precargado desde una llegada que hoy no sale en vivo sigue siendo elegible.
        assertEquals(listOf("Amara", "Igara"), destinationChoices(listOf("Amara", "amara"), "Igara"))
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
    fun destinosRealesDeLaLineaEnLaParada() {
        val catalog = TestData.catalog
        val itinerary = catalog.itineraries.first { it.stops.isNotEmpty() }
        val stop = itinerary.stops.first()
        val live = Arrival(itinerary.lineCod, itinerary.lineId, "Destino visto en vivo", 3, null, ArrivalSource.LIVE, 0, null)
        val other = live.copy(lineId = "otra", destination = "No es de esta línea")
        val destinations = lineDestinationsAtStop(catalog, stop, itinerary.lineCod, listOf(live, other))
        assertTrue(itinerary.destination in destinations)
        assertTrue("Destino visto en vivo" in destinations)
        assertTrue("No es de esta línea" !in destinations)
        assertEquals(destinations.size, destinations.map { it.lowercase() }.distinct().size)
    }
}
