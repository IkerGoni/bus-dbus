package eus.busdonostia.app.domain

/** Índice inmutable de los datos locales que identifican las pantallas de detalle. */
class CatalogIndex(catalog: Catalog) {
    private val stops = catalog.stops.associateBy { it.cod }
    private val stopNameCounts = catalog.stops.groupingBy { searchKey(it.desc) }.eachCount()
    private val publicLines = catalog.lines.associateBy { normalizeLine(it.cod) }
    private val lineAliases = catalog.lines.associateBy { normalizeLine(it.id) }
    private val itineraries = catalog.itineraries.groupBy { it.lineId }

    fun stop(stopId: String): CatalogStop? = stops[stopId.trim()]

    fun hasStopNameHomonym(stop: CatalogStop): Boolean = (stopNameCounts[searchKey(stop.desc)] ?: 0) > 1

    fun line(lineId: String): CatalogLine? {
        val code = normalizeLine(lineId)
        return publicLines[code] ?: lineAliases[code]
    }

    fun itineraries(line: CatalogLine): List<CatalogItinerary> = itineraries[line.id].orEmpty()
}
