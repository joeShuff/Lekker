package app.lekker.client.shopping.domain

import app.lekker.client.units.domain.Units
import app.lekker.ingredients.nameForms
import app.lekker.shopping.Suggestion

/** What was typed, split into an amount, a unit and a name. */
data class Typed(val name: String, val amount: Double? = null, val unit: String? = null)

private val startsWithAmount = Regex("""^(\d+(?:[.,]\d+)?)\s*(.*)$""")
private val spaces = Regex("""\s+""")

/** A rough, instant reading of "2 l milk", to show the item before the server has read it properly. */
fun roughParse(text: String): Typed {
    val (number, rest) = startsWithAmount.find(text.trim())?.destructured ?: return Typed(text.trim())
    val amount = number.replace(',', '.').toDouble()
    val words = rest.split(spaces, limit = 2)
    val unit = if (words.size == 2) Units.lookup(words[0]) else null
    return Typed((if (unit != null) words[1] else rest).trim(), amount, unit?.code)
}

/** Whether two names are the same thing to buy: "courgettes" and "Courgette". */
fun sameItemName(a: String, b: String) = b.trim().lowercase() in nameForms(a)

/** Suggestions for what's being typed. [prefix] is any amount in front, "2 l" of "2 l mi". */
data class Matches(val prefix: String, val suggestions: List<Suggestion>)

/** Suggestions that match [text], best first. Most bought lately comes first of those that match as well. */
fun matchSuggestions(all: List<Suggestion>, text: String, limit: Int = 8): Matches {
    val term = roughParse(text).name.lowercase()
    val typed = text.trimStart()
    val prefix = typed.take(typed.lowercase().lastIndexOf(term).coerceAtLeast(0)).trimEnd()
    return Matches(prefix, bestMatches(all, term, limit, { it.name }, { it.score }))
}

/**
 * Those of [all] that match [text], best first: names that start with it, then names with a word that starts
 * with it, then names that contain it. The highest [score] comes first within each.
 */
fun <T> bestMatches(all: List<T>, text: String, limit: Int = 8, name: (T) -> String, score: (T) -> Double): List<T> {
    val term = text.trim().lowercase()
    if (term.isEmpty()) return emptyList()
    fun rank(name: String) = name.lowercase().let { n ->
        when {
            n.startsWith(term) -> 0
            n.split(' ', '-').any { it.startsWith(term) } -> 1
            term in n -> 2
            else -> null
        }
    }
    return all.mapNotNull { item -> rank(name(item))?.let { it to item } }
        .sortedWith(compareBy({ it.first }, { -score(it.second) }, { name(it.second).lowercase() }))
        .take(limit)
        .map { it.second }
}
