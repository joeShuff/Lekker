package app.lekker.client.shopping.domain

import app.lekker.client.domain.joinNames
import app.lekker.client.domain.label
import app.lekker.client.domain.plus
import app.lekker.client.domain.shortDate
import app.lekker.client.domain.today
import app.lekker.client.units.domain.formatQuantity
import app.lekker.shopping.ItemChange
import app.lekker.shopping.ItemEventDto
import app.lekker.shopping.WantedFor
import kotlin.time.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.TimeZoneContext
import kotlinx.datetime.toLocalDateTime

private val verbs = mapOf(
    "added" to "Added",
    "added_more" to "Added again",
    "changed" to "Changed",
    "ticked" to "Ticked off",
    "unticked" to "Put back on the list",
    "removed" to "Removed",
)

private val fields = mapOf("note" to "Details")

private val priorities = mapOf("optional" to "if seen")

/** What happened and who did it: "Added by Joe through Home Assistant". */
val ItemEventDto.title: String
    get() = listOfNotNull(verbs[kind] ?: "Changed", by?.let { "by $it" }, details.via?.let { "through $it" }).joinToString(" ")

/** The rest of what's known about an event, a line each. */
fun ItemEventDto.lines(unitSystem: String): List<String> = listOfNotNull(
    details.amount?.let { "Amount: ${formatQuantity(it, details.unit, unitSystem)}" },
    reason(details.wantedFor),
    details.shopName?.let { "At $it" },
) + details.changes.map { it.text(unitSystem) }

/** "From the meal plan, for Chilli on Sat 26 Dec", or "For Chilli" when it was added from the recipe. */
private fun reason(wanted: List<WantedFor>): String? {
    if (wanted.isEmpty()) return null
    val names = wanted.map { w ->
        w.name + w.date?.let(LocalDate::parse)?.let { " on ${it.dayOfWeek.label.take(3)} ${shortDate(it)}" }.orEmpty()
    }
    return (if (wanted.any { it.date != null }) "From the meal plan, for " else "For ") + joinNames(names)
}

private fun ItemChange.text(unitSystem: String): String {
    if (field == "checkIfNeeded") return if (to == "true") "Put back under Check if needed" else "Checked, and it is needed"
    fun show(value: String?, unit: String?) = when {
        // An item without an aisle is under Other.
        value == null -> "Other".takeIf { field == "aisle" }
        field == "amount" -> formatQuantity(value.toDoubleOrNull(), unit, unitSystem)
        field == "priority" -> priorities[value] ?: value
        else -> value
    }
    val name = fields[field] ?: field.replaceFirstChar { it.uppercase() }
    val before = show(from, fromUnit)
    val after = show(to, toUnit)
    return when {
        before == null -> "$name set to $after"
        after == null -> "$name removed (was $before)"
        else -> "$name changed from $before to $after"
    }
}

/** "Today, 10:33", "Yesterday, 18:02" or "12 Dec, 09:15". */
fun eventTime(iso: String, today: LocalDate = today(), zone: TimeZone = TimeZoneContext.System.currentTimeZone()): String {
    val at = Instant.parse(iso).toLocalDateTime(zone)
    val day = when (at.date) {
        today -> "Today"
        today + -1 -> "Yesterday"
        else -> shortDate(at.date)
    }
    return "$day, ${at.hour.toString().padStart(2, '0')}:${at.minute.toString().padStart(2, '0')}"
}
