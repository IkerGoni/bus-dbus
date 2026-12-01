package eus.busdonostia.app.domain

/*
 * A06 · Configurar aviso: borrador, escala por tramos, previsión de disparo, validación y dedup
 * (02-domain-contracts.md §1). Puro: sin Android ni java.*. La UI solo pinta y llama a estas funciones.
 */

/**
 * Escala por tramos del slider de antelación (P1-1):
 * 1..15 de 1 en 1 y luego 20..max de 5 en 5 (24 posiciones exactas para 1..60).
 */
fun alertSliderSteps(
    range: IntRange = AlertsConfig().let { it.minMinutesAhead..it.maxMinutesAhead },
    config: AlertsConfig = AlertsConfig(),
): List<Int> {
    if (range.isEmpty()) return emptyList()
    return buildList {
        add(range.first)
        val fineEnd = minOf(range.last, config.sliderFineMaxMinutes)
        for (minute in maxOf(range.first, 1)..fineEnd) {
            add(minute)
        }
        var coarse = config.sliderCoarseStartMinutes
        while (coarse <= range.last) {
            if (coarse >= range.first) add(coarse)
            coarse += config.sliderCoarseStepMinutes
        }
        add(range.last)
    }.distinct().sorted()
}

val DEFAULT_ALERT_SLIDER_STEPS: List<Int> = alertSliderSteps()

/** Convierte una posición discreta del slider a minutos reales dentro de [steps]. */
fun sliderPositionToMinutes(position: Int, steps: List<Int> = DEFAULT_ALERT_SLIDER_STEPS): Int {
    if (steps.isEmpty()) return AlertsConfig().minMinutesAhead
    return steps[position.coerceIn(0, steps.lastIndex)]
}

/** Convierte minutos de antelación a la posición más cercana del slider dentro de [steps]. */
fun minutesToSliderPosition(minutes: Int, steps: List<Int> = DEFAULT_ALERT_SLIDER_STEPS): Int {
    if (steps.isEmpty()) return 0
    var bestIndex = 0
    var bestDistance = Int.MAX_VALUE
    for (index in steps.indices) {
        val distance = kotlin.math.abs(steps[index] - minutes)
        if (distance < bestDistance) {
            bestDistance = distance
            bestIndex = index
        }
    }
    return bestIndex
}

/**
 * Fracción [0f, 1f] del slider a partir de la cual los valores son `>= etaMinutes` (tramo inactivo).
 * Devuelve null si no hay ETA o si toda la escala queda estrictamente por debajo de la ETA.
 */
fun sliderEtaInactiveStartFraction(
    etaMinutes: Int?,
    steps: List<Int> = DEFAULT_ALERT_SLIDER_STEPS,
): Float? {
    if (etaMinutes == null || steps.size < 2) return null
    val firstInactiveIndex = steps.indexOfFirst { it >= etaMinutes }
    if (firstInactiveIndex < 0) return null
    return (firstInactiveIndex.toFloat() / steps.lastIndex.toFloat()).coerceIn(0f, 1f)
}

/**
 * Previsión de disparo basada exclusivamente en el dominio relativo del motor y el reloj del móvil
 * (`fetchedAtMs + minutesAtFetch`), nunca en el campo `hora` publicado por Dbus (P2-1).
 */
sealed interface AlertTriggerPreview {
    /** Sin llegada utilizable (sin ETA, sin servicio, vacío o datos caducados/error). */
    data object NoEta : AlertTriggerPreview

    /** Antelación >= ETA restante: el motor disparará al guardar («Sonará al guardar»). */
    data class ImmediateOnSave(val remainingMin: Int) : AlertTriggerPreview

    /** Disparará en el futuro; [triggerAtMs] está anclado al reloj del móvil. */
    data class Scheduled(
        val triggerAtMs: Long,
        val waitMinutes: Int,
        val remainingMin: Int,
    ) : AlertTriggerPreview
}

/**
 * Calcula la previsión de disparo reutilizando la misma condición relativa que `computeAlertStatus`.
 */
fun computeAlertTriggerPreview(
    arrival: Arrival?,
    minutesAhead: Int,
    nowMs: Long,
    config: AlertsConfig = AlertsConfig(),
): AlertTriggerPreview {
    if (arrival == null) return AlertTriggerPreview.NoEta
    val notifyEarlyMs = config.triggerBufferSec * 1_000L
    val effectiveRemaining = remainingMinutes(arrival, nowMs + notifyEarlyMs)
    val currentRemaining = remainingMinutes(arrival, nowMs)
    if (effectiveRemaining <= minutesAhead) {
        return AlertTriggerPreview.ImmediateOnSave(remainingMin = currentRemaining)
    }
    val arrivalAtMs = estimatedArrivalAtMs(arrival)
    val triggerAtMs = maxOf(nowMs, arrivalAtMs - minutesAhead * 60_000L - notifyEarlyMs)
    return AlertTriggerPreview.Scheduled(
        triggerAtMs = triggerAtMs,
        waitMinutes = (currentRemaining - minutesAhead).coerceAtLeast(1),
        remainingMin = currentRemaining,
    )
}

/**
 * Indica si un disparo real llegó tarde por restricción de batería (decisión Iker 2026-11-30):
 * - Excluye los avisos cuyo disparo inmediato ya estaba previsto al guardar («Sonará al guardar»).
 * - Reactiva el banner si el bus estaba al menos [AlertsConfig.batteryLateTriggerMinMinutes]
 *   minuto(s) por debajo del margen elegido (`minutesAhead - remainingAtTriggerMinutes >= umbral`).
 */
fun isLateBatteryTrigger(
    minutesAhead: Int,
    remainingAtTriggerMinutes: Int,
    expectedImmediateOnSave: Boolean,
    config: AlertsConfig = AlertsConfig(),
): Boolean {
    if (expectedImmediateOnSave) return false
    return (minutesAhead - remainingAtTriggerMinutes) >= config.batteryLateTriggerMinMinutes
}

data class AlertDraft(
    val stopId: String? = null,
    val stopName: String? = null,
    val lineId: String? = null,
    /** null = cualquier destino. */
    val destination: String? = null,
    val minutesAhead: Int = 5,
    val mode: AlertMode = AlertMode.NOTIFICATION,
)

enum class DraftError { NO_STOP, NO_LINE, MINUTES_OUT_OF_RANGE }

/** Errores que impiden guardar; vacío = se puede guardar. */
fun validateDraft(
    draft: AlertDraft,
    config: AlertsConfig = AlertsConfig(),
): List<DraftError> = buildList {
    if (draft.stopId.isNullOrBlank()) add(DraftError.NO_STOP)
    if (draft.lineId.isNullOrBlank()) add(DraftError.NO_LINE)
    if (draft.minutesAhead !in config.minMinutesAhead..config.maxMinutesAhead) {
        add(DraftError.MINUTES_OUT_OF_RANGE)
    }
}

/**
 * Regla a guardar. Guardar vuelve a armar el aviso: activo, vigila desde [nowMs]
 * (caduca a los `expirationDays` desde aquí).
 */
fun AlertDraft.toRule(
    id: String,
    nowMs: Long,
    config: AlertsConfig = AlertsConfig(),
): AlertRule = AlertRule(
    id = id,
    stopId = checkNotNull(stopId),
    // Sin catálogo ni live, el nombre queda vacío: nunca guardar el código de poste como nombre.
    // La UI y las notificaciones muestran R.string.stop_unnamed cuando está vacío.
    stopName = stopName?.takeIf { it.isNotBlank() }.orEmpty(),
    lineId = normalizeLine(checkNotNull(lineId)),
    destination = destination,
    minutesAhead = minutesAhead.coerceIn(config.minMinutesAhead..config.maxMinutesAhead),
    active = true,
    createdAtMs = nowMs,
    mode = mode,
)

/** Borrador para editar una regla existente. */
fun AlertRule.toDraft(): AlertDraft = AlertDraft(
    stopId = stopId,
    stopName = stopName,
    lineId = lineId,
    destination = destination,
    minutesAhead = minutesAhead,
    mode = mode,
)

/** Actualiza el modo del aviso (Notificación o Alarma insistente). */
fun AlertDraft.withMode(mode: AlertMode): AlertDraft = copy(mode = mode)

/** Qué hacer al pulsar Guardar. */
sealed interface SavePlan {
    /** Ya hay otro aviso para (parada, línea): A06 pregunta si actualizarlo. */
    data class NeedsConfirmation(val existing: AlertRule) : SavePlan

    /** Escribir [rule] (insertar si [insert], si no actualizar) y borrar [deleteId] si no es null, en una transacción. */
    data class Write(val rule: AlertRule, val insert: Boolean, val deleteId: String? = null) : SavePlan
}

/**
 * Dedup `(stopId, lineId)`. [editingId] = aviso que se edita (null si es nuevo);
 * [conflict] = otro aviso guardado con la misma (parada, línea), si lo hay.
 * Con [confirmed], el borrador se escribe sobre el aviso existente (conserva su id)
 * y, si se estaba editando otro, ese se borra: queda un único aviso con estos valores.
 */
fun planSave(
    draft: AlertDraft,
    editingId: String?,
    conflict: AlertRule?,
    confirmed: Boolean,
    newId: String,
    nowMs: Long,
    config: AlertsConfig = AlertsConfig(),
): SavePlan {
    val other = conflict?.takeIf { it.id != editingId }
    return when {
        other == null && editingId == null -> SavePlan.Write(draft.toRule(newId, nowMs, config), insert = true)
        other == null -> SavePlan.Write(draft.toRule(checkNotNull(editingId), nowMs, config), insert = false)
        !confirmed -> SavePlan.NeedsConfirmation(other)
        else -> SavePlan.Write(draft.toRule(other.id, nowMs, config), insert = false, deleteId = editingId)
    }
}

/** Activar o pausar con el switch. Reactivar lo vuelve a armar desde [nowMs] (pausado o caducado). */
fun AlertRule.withActive(value: Boolean, nowMs: Long): AlertRule =
    if (value) copy(active = true, createdAtMs = nowMs) else copy(active = false)

/**
 * Destino nominal utilizable para filtrar avisos; `null` si está vacío o es el marcador
 * heredado sin filtro (`Servicio programado`).
 */
fun usableNamedDestination(raw: String?): String? {
    val trimmed = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    return trimmed.takeUnless { destinationsMatch(it, UNKNOWN_DESTINATION) }
}

/**
 * Destinos nominales observados en vivo para [lineId] en [stopId] (GPS u horario), sin usar
 * cadenas del catálogo, blancos ni el marcador heredado `Servicio programado`.
 *
 * [lineId] (entrada del usuario o editor) se resuelve a su código público mediante el catálogo
 * aceptando alias internos en contexto de parada; cada [Arrival.lineId] ya transporta su código
 * público canónico y se compara con [normalizeLine] igual que [findMatchingArrival], evitando
 * reinterpretar una línea pública distinta (p. ej. 32 Puio) como alias interno de otra (28).
 */
fun lineDestinationsAtStop(catalog: Catalog, stopId: String, lineId: String, arrivals: List<Arrival>): List<String> {
    val line = normalizeLine(catalog.toPublicLineId(lineId, stopId))
    if (line.isEmpty()) return emptyList()
    return buildList {
        for (arrival in arrivals) {
            if (normalizeLine(arrival.lineId) != line) continue
            val headsign = usableNamedDestination(arrival.destination) ?: continue
            if (none { destinationsMatch(it, headsign) }) add(headsign)
        }
    }
}

/**
 * Chips de destino nominales de A06: los observados en vivo más el elegido si es un destino
 * nominal válido (p. ej. guardado en edición o precargado desde una fila real). Deduplica con
 * `destinationsMatch` y, en caso de coincidencia equivalente, conserva la grafía elegida/guardada.
 */
fun destinationChoices(destinations: List<String>, chosen: String?): List<String> {
    val deduped = ArrayList<String>()
    for (candidate in destinations) {
        val usable = usableNamedDestination(candidate) ?: continue
        if (deduped.none { destinationsMatch(it, usable) }) deduped.add(usable)
    }
    val chosenRaw = chosen?.takeIf { usableNamedDestination(it) != null } ?: return deduped
    val existingIndex = deduped.indexOfFirst { destinationsMatch(it, chosenRaw) }
    if (existingIndex >= 0) {
        deduped[existingIndex] = chosenRaw
    } else {
        deduped.add(chosenRaw)
    }
    return deduped
}
