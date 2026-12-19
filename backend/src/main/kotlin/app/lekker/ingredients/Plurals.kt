package app.lekker.ingredients

/**
 * The lowercased spellings that count as the same item as [name]: the name itself, then simple
 * English singular and plural forms of its last word, so "2 courgettes" finds "courgette" and
 * "tomato" finds "tomatoes". Only the plain s / es / ies rules: anything irregular needs the
 * ingredient's plural name.
 */
fun nameForms(name: String): List<String> {
    val n = name.trim().lowercase().replace(Regex("\\s+"), " ")
    if (n.isEmpty()) return emptyList()
    val head = n.substringBeforeLast(' ', "").let { if (it.isEmpty()) "" else "$it " }
    val last = n.substringAfterLast(' ')
    val forms = linkedSetOf(last)
    if (last.length > 3 && last.endsWith("ies")) forms += last.dropLast(3) + "y"
    if (last.length > 2 && last.endsWith("s") && !last.endsWith("ss")) forms += last.dropLast(1)
    val esStem = last.removeSuffix("es")
    if (last.length > 3 && last.endsWith("es") && listOf("o", "ch", "sh", "x", "ss", "z").any { esStem.endsWith(it) }) forms += esStem
    if (!last.endsWith("s")) {
        forms += last + "s"
        if (last.endsWith("y") && last.length > 2 && last[last.length - 2] !in "aeiou") forms += last.dropLast(1) + "ies"
        if (last.endsWith("o") || last.endsWith("ch") || last.endsWith("sh") || last.endsWith("x")) forms += last + "es"
    }
    return forms.map { head + it }
}
