package eus.busdonostia.app.domain

/**
 * Minutos restantes para pintar. Nunca segundos: la API no da esa precisión.
 * El reloj de 1 s / 30 s solo decide cuándo baja el minuto.
 */
fun remainingMinutes(arrival: Arrival, nowMs: Long): Int {
    // Si el reloj va por detrás del fetch, el minuto no sube (el TS de referencia daría +1).
    val elapsedMs = nowMs - arrival.fetchedAtMs
    val elapsedMin = if (elapsedMs <= 0L) 0 else (elapsedMs / 60_000L).toInt()
    return maxOf(0, arrival.minutesAtFetch - elapsedMin)
}

fun estimatedArrivalAtMs(arrival: Arrival): Long =
    arrival.fetchedAtMs + arrival.minutesAtFetch * 60_000L

/** Marcador del bot cuando no había destino real al crear el aviso: no filtra. */
const val UNKNOWN_DESTINATION = "Servicio programado"

/** Formato estricto 24 h `HH:mm` emitido por el campo `hora` de Dbus. */
val CLOCK_TIME_24H = Regex("^([01]\\d|2[0-3]):([0-5]\\d)$")

private val SPACES = Regex("\\s+")
private val SEPARATOR_SPACES = Regex("\\s*([-/])\\s*")

private fun normalizeDestination(value: String) =
    value.trim().lowercase().replace(SPACES, " ").replace(SEPARATOR_SPACES, "$1")

/**
 * Igualdad tras normalizar (paridad con `destinationsMatch` de `@dbus/core`):
 * Dbus varía mayúsculas y espacios alrededor de `-`/`/` entre respuestas, pero
 * un destino que contiene a otro es OTRO destino («Altza» no es «Buenavista-Altza»).
 * Nada de contención: consumía avisos de un solo uso con el bus equivocado (A5-02).
 */
fun destinationsMatch(actual: String, expected: String): Boolean {
    val a = normalizeDestination(actual)
    val b = normalizeDestination(expected)
    return a.isNotEmpty() && b.isNotEmpty() && a == b
}

/**
 * Llegada que dispara un aviso (§2; paridad con `findMatchingArrival` de `@dbus/core`):
 * primera de `lineId` (y `destination` si está fijado) con `remainingMinutes <= minutesAhead`,
 * prefiriendo `LIVE` sobre `SCHEDULED`.
 *
 * `lineId` es el código público ya resuelto con [toPublicLineId]: aquí no se acepta el
 * id interno, así `32` nunca casa con la línea pública 28 (diferencia deliberada con
 * `matchesLine` de `@dbus/core`, que acepta ambos).
 */
fun findMatchingArrival(
    arrivals: List<Arrival>,
    lineId: String,
    destination: String?,
    minutesAhead: Int,
    nowMs: Long,
): Arrival? {
    val wanted = normalizeLine(lineId)
    if (wanted.isEmpty()) return null
    val filterDestination = destination?.takeIf {
        normalizeDestination(it) != normalizeDestination(UNKNOWN_DESTINATION)
    }
    val candidates = arrivals.filter { arrival ->
        normalizeLine(arrival.lineId) == wanted &&
            remainingMinutes(arrival, nowMs) <= minutesAhead &&
            (filterDestination == null || destinationsMatch(arrival.destination, filterDestination))
    }
    val live = candidates.filter { it.source == ArrivalSource.LIVE }
    return live.ifEmpty { candidates }.minByOrNull { remainingMinutes(it, nowMs) }
}
