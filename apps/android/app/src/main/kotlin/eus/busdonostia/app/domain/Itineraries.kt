package eus.busdonostia.app.domain

/*
 * Selector de recorrido del detalle de línea (P1-6): un solo patrón para las 39 líneas.
 * Funciones puras sobre los itinerarios del catálogo; los nombres de parada llegan ya
 * resueltos y la UI decide cómo pintarlos. Nunca se exponen ids de itinerario.
 */

/** Opción del selector; [index] es la posición en la lista de itinerarios de la línea. */
data class ItineraryOption(
    val index: Int,
    /** Nombre de la primera parada; null si el catálogo no la recoge (no se inventa). */
    val origin: String?,
    /** Destino tal como viene del catálogo. */
    val destination: String,
    val stopCount: Int,
    /** Otro recorrido comparte destino: la fila añade «desde X · N paradas» para distinguirlo. */
    val ambiguous: Boolean,
)

/** Recorridos con el mismo destino, en el orden en que aparece el primero de ellos. */
data class ItineraryGroup(val destination: String, val options: List<ItineraryOption>)

/**
 * Opciones del selector en el orden del catálogo. [stopName] resuelve el nombre de una parada;
 * [destinationKey] decide qué destinos son el mismo (por defecto, sin tildes ni mayúsculas).
 */
fun itineraryOptions(
    itineraries: List<CatalogItinerary>,
    stopName: (stopId: String) -> String?,
    destinationKey: (String) -> String = ::searchKey,
): List<ItineraryOption> {
    val perDestination = itineraries.groupingBy { destinationKey(it.destination) }.eachCount()
    return itineraries.mapIndexed { index, itinerary ->
        ItineraryOption(
            index = index,
            origin = itinerary.stops.firstOrNull()?.let(stopName)?.takeIf { it.isNotBlank() },
            destination = itinerary.destination,
            stopCount = itinerary.stops.size,
            ambiguous = (perDestination[destinationKey(itinerary.destination)] ?: 0) > 1,
        )
    }
}

/** Agrupa por destino conservando el orden de primera aparición (lista de radio del selector). */
fun groupItineraryOptions(
    options: List<ItineraryOption>,
    destinationKey: (String) -> String = ::searchKey,
): List<ItineraryGroup> =
    options.groupBy { destinationKey(it.destination) }
        .values
        .map { ItineraryGroup(it.first().destination, it) }

/**
 * Índice del recorrido en sentido contrario al de [index], o null si no lo hay (⇄ oculto).
 *
 * [placeKey] identifica el lugar de una parada (p. ej. su nombre sin tildes): las dos
 * direcciones usan postes distintos con el mismo nombre. Preferencia, a igualdad el primero
 * del catálogo:
 * 1. inverso exacto: sale de mi final y termina en mi origen;
 * 2. vuelve a mi origen;
 * 3. sale de mi final.
 * Los recorridos sin paradas o circulares (origen = final) no tienen inverso ni lo son.
 */
fun reverseItineraryIndex(
    itineraries: List<CatalogItinerary>,
    index: Int,
    placeKey: (stopId: String) -> String,
): Int? {
    val current = itineraries.getOrNull(index) ?: return null
    val ends = endsOf(current, placeKey) ?: return null
    var best: Int? = null
    var bestScore = 0
    itineraries.forEachIndexed { i, candidate ->
        if (i == index) return@forEachIndexed
        val other = endsOf(candidate, placeKey) ?: return@forEachIndexed
        val score = when {
            other.first == ends.second && other.second == ends.first -> 3
            other.second == ends.first -> 2
            other.first == ends.second -> 1
            else -> 0
        }
        if (score > bestScore) {
            best = i
            bestScore = score
        }
    }
    return best
}

/** (origen, final) de un recorrido con paradas y no circular. */
private fun endsOf(itinerary: CatalogItinerary, placeKey: (String) -> String): Pair<String, String>? {
    val first = itinerary.stops.firstOrNull() ?: return null
    val last = itinerary.stops.last()
    val ends = placeKey(first) to placeKey(last)
    return ends.takeIf { it.first != it.second }
}
