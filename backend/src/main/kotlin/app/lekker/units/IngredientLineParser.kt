package app.lekker.units

import app.lekker.core.MAX_AMOUNT

data class ParsedLine(val amount: Double?, val unit: String?, val name: String, val note: String?)

/**
 * Splits a written ingredient line like "1 1/2 tbsp olive oil, plus extra" into
 * amount, unit, name and note. Used for imports and quick add.
 */
object IngredientLineParser {
    private val unicodeFractions = mapOf(
        '½' to 0.5, '⅓' to 1.0 / 3, '⅔' to 2.0 / 3, '¼' to 0.25, '¾' to 0.75,
        '⅕' to 0.2, '⅖' to 0.4, '⅗' to 0.6, '⅘' to 0.8, '⅙' to 1.0 / 6, '⅚' to 5.0 / 6,
        '⅛' to 0.125, '⅜' to 0.375, '⅝' to 0.625, '⅞' to 0.875,
    )
    private val fractionChars = unicodeFractions.keys.joinToString("")

    // "1 1/2", "1/2", "1½", "½", "1.5", "1,5", "2-3", "2 to 3"
    private val amountRegex = Regex(
        """^(\d+\s+\d+/\d+|\d+/\d+|\d*[$fractionChars]|\d+(?:[.,]\d+)?)(?:\s*(?:-|–|to)\s*(\d+(?:[.,]\d+)?|\d*[$fractionChars]))?\s*(?:x\s+)?"""
    )

    /** Anything longer isn't an ingredient, and would be slow to search. */
    const val MAX_LINE = 500

    fun parse(raw: String): ParsedLine {
        var line = raw.trim().take(MAX_LINE).trimStart('-', '*', '•', '·').trim()
        var amount: Double? = null
        var unit: String? = null

        amountRegex.find(line)?.let { m ->
            amount = parseNumber(m.groupValues[1])
            line = line.substring(m.range.last + 1).trim()
        }

        if (amount != null) {
            unit = matchUnit(line)?.let { (u, rest) ->
                line = rest
                u.code
            }
            line = line.removePrefix("of ").trim()
        }

        var note: String? = null
        // "(about 400g)" anywhere becomes part of the note.
        val parens = Regex("""\(([^)]*)\)""").findAll(line).map { it.groupValues[1].trim() }.filter { it.isNotEmpty() }.toList()
        line = line.replace(Regex("""\s*\([^)]*\)"""), "").trim()
        val comma = line.indexOf(',')
        if (comma > 0) {
            note = line.substring(comma + 1).trim()
            line = line.substring(0, comma).trim()
        }
        val notes = (parens + listOfNotNull(note)).filter { it.isNotBlank() }
        return ParsedLine(amount, unit, line.ifBlank { raw.trim().take(MAX_LINE) }, notes.joinToString(", ").ifBlank { null })
    }

    private fun matchUnit(text: String): Pair<UnitDef, String>? {
        for (spelling in Units.spellings) {
            if (text.length < spelling.length) continue
            val candidate = text.substring(0, spelling.length)
            val after = text.substring(spelling.length)
            // The unit must end at a word boundary: "g " or "g" at the end, not "garlic".
            if (after.isNotEmpty() && (after[0].isLetterOrDigit())) continue
            val unit = Units.lookup(candidate) ?: continue
            if (!candidate.equals(spelling, ignoreCase = spelling != "T" && spelling != "t")) continue
            // Bare "x"/"t"/"c" are too ambiguous unless followed by a space.
            if (spelling.length == 1 && spelling !in setOf("g", "l") && !after.startsWith(" ")) continue
            return unit to after.trimStart('.', ' ')
        }
        return null
    }

    /** A written number, or null when it isn't one or is too big to be an amount. */
    fun parseNumber(text: String): Double? = readNumber(text)?.takeIf { it <= MAX_AMOUNT }

    private fun readNumber(text: String): Double? {
        val t = text.trim()
        if (t.isEmpty()) return null
        if (' ' in t) {
            val (whole, frac) = t.split(Regex("\\s+"), limit = 2)
            return (whole.toDoubleOrNull() ?: return null) + (parseNumber(frac) ?: return null)
        }
        if ('/' in t) {
            val (a, b) = t.split('/', limit = 2)
            val d = b.toDoubleOrNull() ?: return null
            return if (d == 0.0) null else (a.toDoubleOrNull() ?: return null) / d
        }
        val last = t.last()
        if (last in unicodeFractions) {
            val whole = t.dropLast(1).ifEmpty { "0" }.toDoubleOrNull() ?: return null
            return whole + unicodeFractions.getValue(last)
        }
        return t.replace(',', '.').toDoubleOrNull()
    }
}
