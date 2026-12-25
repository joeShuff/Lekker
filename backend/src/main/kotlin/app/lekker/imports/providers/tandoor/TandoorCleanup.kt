package app.lekker.imports.providers.tandoor

import app.lekker.units.IngredientLineParser
import app.lekker.units.Units

/** One ingredient line after tidying up what Tandoor's own parser stored. */
data class CleanIngredient(val name: String, val amount: Double?, val unit: String?, val note: String?)

/**
 * Tandoor's ingredient parser often stores half a line in the wrong field, especially for
 * recipes scraped from US sites: "2 cups (300 g) flour" becomes unit "cups" and food
 * "(300 g) flour", and "1 red onion" becomes unit "red" and food "onion". This puts the
 * pieces back together, preferring metric amounts when the recipe gives both.
 */
object TandoorCleanup {
    /** Longer than any real ingredient or note about one. */
    private const val MAX_LENGTH = 1000

    /** Words Tandoor took for a unit that describe the ingredient rather than name it. */
    private val descriptors = setOf(
        "large", "small", "medium", "mini", "medium-to-large", "heaped", "plump", "ripe", "overripe", "soft",
        "fresh", "dried", "cooked", "good-quality", "regular", "tightly", "beaten", "unbaked", "refrigerated",
        "floury", "level", "rounded", "big", "thin", "thick", "whole", "chopped", "sliced",
    )

    /** Words Tandoor took for a unit when the line had a range or a list, like "8 to 9 tomatoes". */
    private val connectors = setOf("and", "to", "or", "+", "-", "–", "x")

    /** Food names that are really the unit, as in unit "garlic" with food "cloves". */
    private val countNouns = mapOf(
        "clove" to "clove", "cloves" to "clove", "stalk" to "stick", "stalks" to "stick", "stick" to "stick",
        "sticks" to "stick", "sprig" to "sprig", "sprigs" to "sprig", "bunch" to "bunch", "bunches" to "bunch",
    )

    /** Imperial or US units worth swapping for a metric amount the recipe also gives. */
    private val swapForMetric = setOf("cup", "oz", "lb", "floz", "pt", "qt", "stick")

    private val metricInText = Regex("""(\d+(?:[.,]\d+)?)\s*(kg|g|ml|l|cl)\b""", RegexOption.IGNORE_CASE)
    private val imperialInText = Regex(
        """^[\d½¼¾⅓⅔.,/\s-]*\s*(cups?|tbsps?|tsps?|tablespoons?|teaspoons?|oz|ounces?|lbs?|pounds?|fl\.?\s*oz|inch(es)?|-inch)\b.*$""",
        RegexOption.IGNORE_CASE,
    )

    private val leadingSize = Regex(
        """^([\d./½¼¾⅓⅔-]+\s*(?:kg|g|ml|l|lbs?|oz|cups?|tbsp|tsp|cm|"|-inch)\b?(?:\s*/\s*[\d.]+\s*(?:oz|"|in))?(?:\s+(?:cans?|tins?|sachets?|packs?|jars?))?)\s+(.+)$""",
        RegexOption.IGNORE_CASE,
    )

    fun unit(name: String?): String? {
        if (name.isNullOrBlank()) return null
        val t = name.trim().replace(Regex("""\((e?s)\)$"""), "$1")
        Units.lookup(t)?.let { return it.code }
        Units.lookup(t.replace(Regex("""\((e?s)\)$"""), ""))?.let { return it.code }
        // "g/14oz", "ml/3fl": metric first, imperial after the slash
        if ('/' in t) Units.lookup(t.substringBefore('/'))?.let { return it.code }
        return null
    }

    /**
     * [unitHasPlural] is true when Tandoor knew a plural for the unit. Real units like "Dose"/"Dosen"
     * have one; words its parser mistook for units ("red", "large") don't, so only those join the name.
     */
    fun clean(amount: Double?, unitName: String?, foodName: String, note: String?, unitHasPlural: Boolean = false): CleanIngredient {
        return tidy(amount, unitName?.short(), foodName.short(), note?.short(), unitHasPlural)
    }

    /** Short and with single spaces, as the patterns here are slow on long runs of them. */
    private fun String.short() = take(MAX_LENGTH).replace(Regex("\\s+"), " ")

    private fun tidy(amount: Double?, unitName: String?, foodName: String, note: String?, unitHasPlural: Boolean): CleanIngredient {
        var amt = amount
        var unit = unit(unitName)
        val unitWord = if (unit == null) unitName?.trim()?.takeIf { it.isNotEmpty() } else null
        val notes = mutableListOf<String>()

        // A food name with an unclosed bracket carries on in the note: "(16 Tbsp" + "226g) butter".
        var text = foodName.trim()
        var rest = note?.trim().orEmpty()
        if (text.count { it == '(' } > text.count { it == ')' } && rest.isNotEmpty()) {
            text = "$text, $rest"
            rest = ""
        }
        if (rest.isNotEmpty()) notes += rest

        // A leading "(300 g)" or "(tightly packed)" before the food.
        if (text.startsWith("(")) {
            val close = matchingClose(text)
            val inner = if (close > 0) text.substring(1, close) else text.substring(1)
            text = if (close > 0) text.substring(close + 1) else ""
            val metric = metricInText.find(inner)
            val canSwap = unit == null && unitWord == null || unit in swapForMetric
            if (metric != null && canSwap && amt != null) {
                amt = metric.groupValues[1].replace(',', '.').toDouble()
                unit = unit(metric.groupValues[2])
            }
            inner.split(',', '|', '/').map { it.trim() }
                .filter { it.isNotEmpty() && metricInText.matchEntire(it) == null && !imperialInText.matches(it) }
                .let { if (metric == null || !canSwap) it + listOfNotNull(metric?.value) else it }
                .let { notes.addAll(0, it) }
        }
        // Drop stray numbers Tandoor left at the end ("670 g) 1.5 670") and tidy punctuation.
        text = text.replace(Regex("""(\s+\d+(?:[.,]\d+)?)+\s*$"""), "")
        text = text.trim().trimStart(',', ')', ' ').trim()

        var name = text
        when {
            unitWord == null -> {}
            unitWord.lowercase() in descriptors || unitHasPlural && name.isNotEmpty() -> notes.add(0, unitWord)
            unitWord.lowercase() in connectors || unitWord.first().isDigit() || unitWord.first() == '(' -> {
                // "8 to 9 medium tomatoes": the line was a range; keep the first number and say the rest.
                val parsed = IngredientLineParser.parse(name)
                if (parsed.amount != null) {
                    notes.add(0, "${fmt(amt)} ${unitWord.trim('(')} ${fmt(parsed.amount)}".replace(Regex("\\s+"), " "))
                    if (parsed.unit != null && unit == null) unit = parsed.unit
                    name = parsed.name
                    parsed.note?.let { notes.add(1.coerceAtMost(notes.size), it) }
                }
            }
            name.isEmpty() -> name = unitWord
            name.lowercase() in countNouns -> {
                val asUnit = countNouns.getValue(name.lowercase())
                if (unit(asUnit) != null) { unit = unit(asUnit); name = unitWord } else name = "$unitWord $name"
            }
            unitWord.lowercase() in setOf("unit", "units", "unit(s)", "stuk(s)", "stuks", "stuk") -> {}
            else -> name = "$unitWord $name"
        }

        // A size left at the front of the name: "400g can chopped tomatoes", "2.5 lb chuck beef".
        leadingSize.matchEntire(name)?.let { m ->
            notes.add(0, m.groupValues[1].trim())
            name = m.groupValues[2]
        }

        // Anything still in brackets in the name is a note: "flour (plain / all purpose".
        val bracket = name.indexOf('(')
        if (bracket > 0) {
            notes.add(0, name.substring(bracket).trim('(', ')', ' ', ','))
            name = name.substring(0, bracket)
        }
        name = name.replace(Regex("""[()]"""), "").replace(Regex("\\s+"), " ").trim().trim(',').trim()
        if (name.isEmpty()) name = foodName.replace(Regex("""[()]"""), "").trim().ifEmpty { "Ingredient" }

        val noteText = notes.map { it.replace(Regex("""^[\s,;]+|[\s,;]+$"""), "") }
            .map { balance(it) }
            .map { if (it.startsWith("(") && it.endsWith(")") && matchingClose(it) == it.length - 1) it.substring(1, it.length - 1).trim() else it }
            .filter { it.isNotBlank() }
            .distinct()
            .joinToString(", ")
            .ifBlank { null }
        return CleanIngredient(name, amt, unit, noteText)
    }

    private fun matchingClose(text: String): Int {
        var depth = 0
        for ((i, c) in text.withIndex()) {
            if (c == '(') depth++
            if (c == ')') { depth--; if (depth == 0) return i }
        }
        return -1
    }

    /** Removes brackets that don't pair up, so a note never reads "226g) softened". */
    private fun balance(s: String): String {
        var t = s
        while (t.count { it == ')' } > t.count { it == '(' } && ')' in t) {
            val i = t.indexOf(')')
            t = t.removeRange(i, i + 1)
        }
        while (t.count { it == '(' } > t.count { it == ')' } && '(' in t) {
            val i = t.lastIndexOf('(')
            t = t.removeRange(i, i + 1)
        }
        return t.replace(Regex("\\s+"), " ").trim()
    }

    private fun fmt(d: Double?) = when {
        d == null -> ""
        d == Math.floor(d) -> d.toLong().toString()
        else -> d.toString()
    }
}
