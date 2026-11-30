package eus.busdonostia.app.domain

/*
 * Normalización de nombres del catálogo y de la API exclusivamente para mostrarlos en UI
 * y notificaciones. Nunca se usa para cotejar destinos ni para modificar el catálogo: el
 * emparejamiento con Dbus (`destinationsMatch`, `findMatchingArrival`) opera siempre sobre
 * el texto crudo.
 *
 * Kotlin puro (KMP): sin `java.util.Locale`, `java.text`, `java.time` ni dependencias Android.
 */

private fun Char.isCollapsibleSpace(): Boolean = this == ' ' || this == '\t'

private fun Char.isSeparatorDash(): Boolean = this == '-' || this == '\u2013'

private fun Char.isCombiningMark(): Boolean =
    category == CharCategory.NON_SPACING_MARK ||
        category == CharCategory.COMBINING_SPACING_MARK ||
        category == CharCategory.ENCLOSING_MARK

/**
 * Normaliza un nombre de parada o destino para su presentación visual:
 * 1. Recorta extremos y colapsa espacios ASCII y tabulaciones interiores en un único espacio,
 *    conservando el espacio inseparable (`\u00A0`) y los saltos de línea interiores.
 * 2. Corrige el espaciado asimétrico en guiones (`-`) y rayas (`–`) a `A - B`, respetando
 *    las dos formas canónicas (`A-B` y `A - B`).
 * 3. Separa palabras pegadas cuando una letra base minúscula (con o sin marcas combinantes)
 *    precede a una mayúscula (`SanRoque` → `San Roque`, `Jose\u0301Berri` → `Jose\u0301 Berri`),
 *    conservando los caracteres originales y sin alterar abreviaturas con punto (`J.M.`) ni
 *    siglas (`UPV`, `EHU`, `IES`).
 * 4. Corrige palabras que empiezan por dos mayúsculas seguidas de minúsculas (`BIdebieta` →
 *    `Bidebieta`), sin alterar palabras totalmente en mayúsculas.
 *
 * Es pura e idempotente (`displayDestination(displayDestination(x)) == displayDestination(x)`).
 */
fun displayDestination(raw: String): String {
    val collapsed = collapseWhitespace(raw)
    if (collapsed.isEmpty()) return ""
    val withDashes = fixAsymmetricDashes(collapsed)
    val separated = splitJoinedWords(withDashes)
    return fixLeadingDoubleUppercase(separated)
}

private fun collapseWhitespace(raw: String): String {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return ""
    return buildString(trimmed.length) {
        var inCollapsibleSpace = false
        for (ch in trimmed) {
            if (ch.isCollapsibleSpace()) {
                if (!inCollapsibleSpace) {
                    append(' ')
                    inCollapsibleSpace = true
                }
            } else {
                append(ch)
                inCollapsibleSpace = false
            }
        }
    }
}

private fun fixAsymmetricDashes(input: String): String = buildString(input.length + 4) {
    for (i in input.indices) {
        val ch = input[i]
        if (ch.isSeparatorDash()) {
            val prev = input.getOrNull(i - 1)
            val next = input.getOrNull(i + 1)
            if (
                prev != null && next != null &&
                !prev.isSeparatorDash() && !next.isSeparatorDash() &&
                prev != '\n' && prev != '\r' && next != '\n' && next != '\r'
            ) {
                when {
                    prev == ' ' && next != ' ' -> {
                        append(ch)
                        append(' ')
                        continue
                    }
                    prev != ' ' && next == ' ' -> {
                        append(' ')
                        append(ch)
                        continue
                    }
                }
            }
        }
        append(ch)
    }
}

private fun splitJoinedWords(input: String): String = buildString(input.length + 4) {
    for (i in input.indices) {
        val ch = input[i]
        if (i > 0 && ch.isLetter() && ch.isUpperCase()) {
            var prevBaseIdx = i - 1
            while (prevBaseIdx >= 0 && input[prevBaseIdx].isCombiningMark()) {
                prevBaseIdx--
            }
            if (prevBaseIdx >= 0) {
                val prevBase = input[prevBaseIdx]
                if (prevBase.isLetter() && prevBase.isLowerCase()) {
                    append(' ')
                }
            }
        }
        append(ch)
    }
}

private fun fixLeadingDoubleUppercase(input: String): String = buildString(input.length) {
    var i = 0
    while (i < input.length) {
        if (!input[i].isLetter()) {
            append(input[i])
            i++
            continue
        }
        var end = i
        val baseIndices = mutableListOf<Int>()
        while (end < input.length && (input[end].isLetter() || input[end].isCombiningMark())) {
            if (input[end].isLetter()) {
                baseIndices += end
            }
            end++
        }
        if (
            baseIndices.size >= 3 &&
            input[baseIndices[0]].isUpperCase() &&
            input[baseIndices[1]].isUpperCase() &&
            (2 until baseIndices.size).all { input[baseIndices[it]].isLowerCase() }
        ) {
            val secondUpperIdx = baseIndices[1]
            append(input, i, secondUpperIdx)
            append(input[secondUpperIdx].lowercaseChar())
            append(input, secondUpperIdx + 1, end)
        } else {
            append(input, i, end)
        }
        i = end
    }
}
