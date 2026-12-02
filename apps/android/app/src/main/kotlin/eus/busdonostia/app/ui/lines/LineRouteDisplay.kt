package eus.busdonostia.app.ui.lines

private val ATTACHED_ROUTE_SEPARATOR = Regex("([–—/-])(?=[^\\s\u200B])")

/**
 * Inserta un punto de salto invisible (`\u200B`) tras separadores pegados (`-`, `–`, `—`, `/`)
 * exclusivamente para presentar nombres y recorridos largos en la UI de Líneas (p. ej. línea 38:
 * `Larratxo-Altza-Eskalantegi-Molinao`) sin alterar `displayDestination`, la búsqueda ni el
 * catálogo. La UI que la pinte debe conservar la semántica limpia con `AnnotatedString`.
 */
internal fun breakableLineRouteText(text: String): String =
    text.replace(ATTACHED_ROUTE_SEPARATOR, "$1\u200B")
