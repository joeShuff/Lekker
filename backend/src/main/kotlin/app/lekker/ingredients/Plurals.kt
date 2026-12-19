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

/**
 * A best guess at the singular of [name], for showing "1 egg" when an ingredient was saved as
 * "eggs" with no plural name. Only the last word changes, by the plain ies / oes / ches / shes /
 * xes / s rules; words ending in ss, us or is ("cress", "hummus", "anise") stay as they are.
 */
fun singularOf(name: String): String {
    val trimmed = name.trim()
    val head = trimmed.substringBeforeLast(' ', "").let { if (it.isEmpty()) "" else "$it " }
    val last = trimmed.substringAfterLast(' ')
    val lower = last.lowercase()
    val singular = when {
        lower.length <= 3 || !lower.endsWith("s") -> last
        listOf("ss", "us", "is").any { lower.endsWith(it) } -> last
        lower.endsWith("ies") -> last.dropLast(3) + "y"
        listOf("oes", "ches", "shes", "xes", "sses", "zes").any { lower.endsWith(it) } -> last.dropLast(2)
        else -> last.dropLast(1)
    }
    return head + singular
}
