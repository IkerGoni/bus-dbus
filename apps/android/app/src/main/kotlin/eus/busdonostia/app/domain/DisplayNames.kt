package eus.busdonostia.app.domain

/*
 * Normalización de nombres del catálogo y de la API exclusivamente para mostrarlos en UI
 * y notificaciones. Nunca se usa para cotejar destinos ni para modificar el catálogo: el
 * emparejamiento con Dbus (`destinationsMatch`, `findMatchingArrival`) opera siempre sobre
 * el texto crudo.
 *
 * Kotlin puro (KMP): sin `java.util.Locale`, `java.text`, `java.time` ni dependencias Android.
 */

private fun Char.isSeparatorDash(): Boolean = this == '-' || this == '\u2013'

/**
 * Normaliza un nombre de parada o destino para su presentación visual:
 * 1. Recorta extremos y colapsa espacios repetidos o tabulaciones en un único espacio.
 * 2. Corrige el espaciado asimétrico en guiones (`-`) y rayas (`–`) a `A - B`, respetando
 *    las dos formas canónicas (`A-B` y `A - B`).
 * 3. Separa palabras pegadas cuando una minúscula precede a una mayúscula (`SanRoque` →
 *    `San Roque`), sin alterar abreviaturas con punto (`J.M.`) ni siglas (`UPV`, `EHU`, `IES`).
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
        var inWhitespace = false
        for (ch in trimmed) {
            if (ch.isWhitespace()) {
                if (!inWhitespace) {
                    append(' ')
                    inWhitespace = true
                }
            } else {
                append(ch)
                inWhitespace = false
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
            if (prev != null && next != null && !prev.isSeparatorDash() && !next.isSeparatorDash()) {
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
        if (i > 0) {
            val prev = input[i - 1]
            if (prev.isLetter() && prev.isLowerCase() && ch.isLetter() && ch.isUpperCase()) {
                append(' ')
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
        while (end < input.length && input[end].isLetter()) {
            end++
        }
        val length = end - i
        if (
            length >= 3 &&
            input[i].isUpperCase() &&
            input[i + 1].isUpperCase() &&
            (i + 2 until end).all { input[it].isLowerCase() }
        ) {
            append(input[i])
            append(input[i + 1].lowercaseChar())
            append(input, i + 2, end)
        } else {
            append(input, i, end)
        }
        i = end
    }
}
