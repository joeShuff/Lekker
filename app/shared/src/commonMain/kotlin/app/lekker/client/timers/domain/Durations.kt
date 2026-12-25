package app.lekker.client.timers.domain

import app.lekker.client.domain.formatMinutes
import kotlin.math.roundToInt

/** A length of time found in step text, in seconds. [high] is set for a range such as "10 to 15 minutes". */
data class Duration(val index: Int, val text: String, val low: Int, val high: Int? = null)

// The same rules as the web app's durations.ts. Change them together.
private val words = listOf("one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten")
private val fractions = mapOf('½' to 1 / 2.0, '¼' to 1 / 4.0, '¾' to 3 / 4.0, '⅓' to 1 / 3.0, '⅔' to 2 / 3.0)

// Gaps and numbers have a longest length, so text full of either doesn't take forever to search.
private val number =
    """(?:\d{1,6}[\s-]{1,3}\d/\d|\d/\d|\d{1,6}\s{0,3}[½¼¾⅓⅔]|[½¼¾⅓⅔]|\d{1,6}(?:[.,]\d{1,6})?(?:\s{1,3}and\s{1,3}a\s{1,3}half)?|(?:${words.joinToString("|")})(?:\s{1,3}and\s{1,3}a\s{1,3}half)?)"""
private const val HOURS = "(?:hours?|hrs?|h)"
private const val MINUTES = "(?:minutes?|mins?|m)"
private const val SECONDS = "(?:seconds?|secs?|s)"

/** The end of a unit: not halfway through a word, and not an area such as m². */
private const val END = """(?![\p{L}²³])"""
private const val JOIN = """(?:\s{0,3},\s{0,3}|\s{1,3}and\s{1,3}|\s{0,3})"""

private fun of(unit: String) = """$number\s{0,3}-?\s{0,3}$unit$END"""

/** One time: "20 mins", "1 hour 15 minutes", "1h30", "half an hour", "an hour and a half". */
private val single = listOf(
    """\d{1,6}h\d{2}(?!\d)$END""",
    """half\s{1,3}an?\s{1,3}(?:hour|minute)$END""",
    """an?\s{1,3}(?:hour|minute)$END(?:\s{1,3}and\s{1,3}a\s{1,3}half$END)?""",
    "${of(HOURS)}(?:$JOIN${of(MINUTES)})?(?:$JOIN${of(SECONDS)})?",
    "${of(MINUTES)}(?:$JOIN${of(SECONDS)})?",
    of(SECONDS),
).joinToString("|", "(?:", ")")

private const val SEPARATOR = """(?:\s{0,3}[-–—]\s{0,3}|\s{1,3}(?:to|or)\s{1,3})"""
private const val ANY_UNIT = "(?:$HOURS|$MINUTES|$SECONDS)"

/** Groups: 1 and 2 are "45 minutes to 1 hour", 3 to 5 are "10-15 minutes" with its unit, 6 is a single time. */
private val pattern = Regex(
    listOf(
        "($single)$SEPARATOR($single)",
        // Not "1-1/2 hours", which is one and a half.
        """(?!\d{1,6}-\d/\d\s{0,3}-?\s{0,3}$ANY_UNIT$END)($number)$SEPARATOR($number\s{0,3}-?\s{0,3}($HOURS|$MINUTES|$SECONDS)$END)""",
        "($single)",
    ).joinToString("|"),
    RegexOption.IGNORE_CASE,
)

/** Part of a longer word or number, such as "x10 m" or "£1.50". */
private val partOfSomething = Regex("""[\p{L}\d.,/°£$€]$""")

/** Finds the times in plain text. Temperatures, sizes and amounts have other units, so they never match. */
fun findDurations(text: String): List<Duration> = buildList {
    var at = 0
    while (at <= text.length) {
        val m = pattern.find(text, at) ?: break
        val start = m.range.first
        if (partOfSomething.containsMatchIn(text.substring(maxOf(0, start - 2), start))) {
            at = start + 1
            continue
        }
        val (from, to, low, high, unit) = m.groupValues.drop(1)
        val a = when {
            from.isNotEmpty() -> secondsIn(from)
            low.isNotEmpty() -> numberIn(low) * unitSeconds(unit)
            else -> secondsIn(m.value)
        }
        val b = to.ifEmpty { high }.ifEmpty { null }?.let(::secondsIn)
        val found = when {
            b == null || a < b -> Duration(start, m.value, a.roundToInt(), b?.roundToInt())
            // Not a range after all: "5 minutes or 1 minute" is two times, "gas 7 - 5 minutes" is just 5 minutes.
            from.isNotEmpty() -> Duration(start, from, a.roundToInt())
            else -> Duration(m.range.last + 1 - high.length, high, b.roundToInt())
        }
        at = found.index + found.text.length
        if (found.low > 0) add(found)
    }
}

private val halfMore = Regex("""and\s+a\s+half$""")
private val fraction = Regex("""^(?:(\d+)[\s-]+)?(\d)/(\d)$""")
private val space = Regex("""\s""")

private fun numberIn(text: String): Double {
    val t = text.lowercase().trim()
    fraction.find(t)?.destructured?.let { (whole, top, bottom) ->
        return (whole.toDoubleOrNull() ?: 0.0) + if (bottom == "0") 0.0 else top.toDouble() / bottom.toDouble()
    }
    fractions[t.last()]?.let { return (t.dropLast(1).trim().toDoubleOrNull() ?: 0.0) + it }
    val first = t.split(space).first()
    val word = words.indexOf(first)
    val value = if (word >= 0) word + 1.0 else first.replace(',', '.').toDouble()
    return if (halfMore.containsMatchIn(t)) value + 0.5 else value
}

private fun unitSeconds(unit: String) = when (unit.first().lowercaseChar()) {
    'h' -> 3600
    'm' -> 60
    else -> 1
}

private val compact = Regex("""^(\d+)h(\d{2})$""", RegexOption.IGNORE_CASE)
private val worded = Regex("""^(half\s+)?an?\s+(hour|minute)(\s+and\s+a\s+half)?$""", RegexOption.IGNORE_CASE)
private val amounts = Regex("""($number)\s{0,3}-?\s{0,3}($HOURS|$MINUTES|$SECONDS)$END""", RegexOption.IGNORE_CASE)

private fun secondsIn(text: String): Double {
    compact.find(text)?.destructured?.let { (h, m) -> return h.toDouble() * 3600 + m.toDouble() * 60 }
    worded.find(text)?.destructured?.let { (half, unit, more) ->
        return unitSeconds(unit) * if (half.isNotEmpty()) 0.5 else if (more.isNotEmpty()) 1.5 else 1.0
    }
    return amounts.findAll(text).sumOf { numberIn(it.groupValues[1]) * unitSeconds(it.groupValues[2]) }
}

/** "1 h 15 min", "45 sec", "1 min 30 sec". */
fun formatSeconds(total: Int): String =
    listOf(formatMinutes(total / 60), if (total % 60 > 0) "${total % 60} sec" else "").filter { it.isNotEmpty() }.joinToString(" ")

/** The slider step for choosing within a range. It always divides the range, so both ends can be reached. */
fun rangeStep(low: Int, high: Int): Int {
    val span = high - low
    val nice = listOfNotNull(300.takeIf { span > 3600 }, 60.takeIf { span > 300 }, 30.takeIf { span > 60 }, 5)
    return nice.find { span % it == 0 } ?: 1
}
