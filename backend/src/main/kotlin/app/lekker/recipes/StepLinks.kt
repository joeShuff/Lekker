package app.lekker.recipes

import app.lekker.units.IngredientLineParser
import app.lekker.units.Units

/**
 * Ingredient links inside step text, so a step's amounts scale with the recipe.
 *
 * Stored form, which the API returns:  `{{ingredient:12}}` (the recipe's whole amount of ingredient 12)
 * or `{{ingredient:12|100|g}}` (part of it, e.g. "add half the butter").
 *
 * Written form, which people type and the editor shows:  `{{Butter}}` or `{{Butter|100 g}}`.
 * On save, written links are matched by name to the recipe's own ingredients and turned into
 * stored links. A name that matches none of them is left as plain text.
 */
object StepLinks {
    // Neither pattern can match the same text two ways or run past the next link, so long text stays quick.
    private val token = Regex("""\{\{([^{}|]+)(?:\|([^{}]*))?}}""")
    private val stored = Regex("""ingredient:(\d{1,18})""")

    /** A link as the API returns it: ingredient id, then amount and unit when it's only part of the ingredient. */
    val storedLink = Regex("""\{\{ingredient:(\d{1,18})(?:\|([^{|}]*)\|([^{}]*))?}}""")

    data class Line(val ingredientId: Long, val name: String, val pluralName: String?)

    /** Turns written links into stored ones, using the recipe's ingredient lines. */
    fun resolve(text: String, lines: List<Line>): String {
        val byName = buildMap {
            for (l in lines) {
                putIfAbsent(l.name.trim().lowercase(), l)
                l.pluralName?.let { putIfAbsent(it.trim().lowercase(), l) }
            }
        }
        val ids = lines.map { it.ingredientId }.toSet()
        return token.replace(text) { m ->
            val ref = m.groupValues[1].trim()
            val part = m.groups[2]?.value?.trim()
            val storedId = stored.matchEntire(ref)?.groupValues?.get(1)?.toLong()
            val line = if (storedId != null) lines.firstOrNull { it.ingredientId == storedId } else byName[ref.lowercase()]
            when {
                line != null -> stored(line.ingredientId, part)
                // A stored link whose ingredient was taken out of the recipe: keep the amount, drop the link.
                storedId != null && storedId !in ids -> plain(part, null)
                else -> plain(part, ref)
            }
        }
    }

    private fun stored(id: Long, part: String?): String {
        if (part.isNullOrBlank()) return "{{ingredient:$id}}"
        val parts = part.split('|')
        // Already stored as "100|g", or written as "100 g".
        val (amount, unit) = if (parts.size == 2 && parts[0].toDoubleOrNull() != null) {
            parts[0].toDouble() to parts[1].ifBlank { null }
        } else {
            val parsed = IngredientLineParser.parse("$part x")
            (parsed.amount ?: return "{{ingredient:$id}}") to parsed.unit
        }
        val amountText = if (amount == Math.floor(amount)) amount.toLong().toString() else amount.toString()
        return "{{ingredient:$id|$amountText|${unit?.takeIf { Units.isValid(it) } ?: ""}}}"
    }

    private fun plain(part: String?, name: String?): String =
        listOfNotNull(part?.replace('|', ' ')?.trim()?.ifBlank { null }, name).joinToString(" ")

    /** Points links at another ingredient, after two ingredients are merged. */
    fun retarget(text: String, from: Long, to: Long): String =
        text.replace(Regex("""\{\{ingredient:$from([|}])""")) { "{{ingredient:$to${it.groupValues[1]}" }

    /** Gives every link a new ingredient id. One without a new id becomes plain text. */
    fun renumber(text: String, newId: (Long) -> Long?): String = storedLink.replace(text) { m ->
        val id = newId(m.groupValues[1].toLong())
        val part = m.value.substringAfter('|', "").removeSuffix("}}")
        when {
            id == null -> plain(part, null)
            part.isEmpty() -> "{{ingredient:$id}}"
            else -> "{{ingredient:$id|$part}}"
        }
    }
}
