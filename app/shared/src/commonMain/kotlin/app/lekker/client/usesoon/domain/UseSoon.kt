package app.lekker.client.usesoon.domain

import app.lekker.client.domain.joinNames
import app.lekker.client.domain.label
import app.lekker.client.domain.lowerFirst
import app.lekker.client.domain.plus
import app.lekker.client.domain.shortDate
import app.lekker.client.domain.today
import app.lekker.client.recipes.domain.Have
import app.lekker.household.HouseholdFeatures
import app.lekker.usesoon.UseSoonItem
import kotlinx.datetime.LocalDate

val UseSoonItem.isBought: Boolean get() = source == "shopping"

/** The last day it's probably good. */
val UseSoonItem.bestDay: LocalDate get() = LocalDate.parse(bestBy)

/** What to show a household with these [features]: not what's in the fridge when nobody can see that. */
fun List<UseSoonItem>.shownWith(features: HouseholdFeatures) = if (features.freezer) this else filter { it.isBought }

fun UseSoonItem.isSame(other: UseSoonItem) = source == other.source && id == other.id

/** "today", "yesterday", "Saturday", or "8 Dec" from a week ago, when the weekday alone would be unclear. */
private fun pastDay(day: LocalDate, today: LocalDate) = when {
    day >= today -> "today"
    day == today + -1 -> "yesterday"
    day > today + -7 -> day.dayOfWeek.label
    else -> shortDate(day)
}

/** Why something is on the list: "Bought Saturday, keeps about 5 days". */
fun whyText(item: UseSoonItem, today: LocalDate = today()): String {
    val from = pastDay(LocalDate.parse(item.since), today)
    val days = "about ${daysText(item.keepDays)}"
    if (item.isBought) return "Bought $from, keeps $days"
    return "In the fridge since $from, ${if (item.recipeId != null) "leftovers keep" else "keeps"} $days"
}

fun daysText(days: Int) = if (days == 1) "1 day" else "$days days"

/** What still needs eating, by when: past its guess, today, then day by day. */
fun groupByDay(items: List<UseSoonItem>, today: LocalDate = today()): Map<String, List<UseSoonItem>> = items.groupBy {
    val day = it.bestDay
    when {
        day < today -> "Check it first"
        day == today -> "Today"
        day == today + 1 -> "By tomorrow"
        else -> "By ${day.dayOfWeek.label}"
    }
}

/** One line about whatever is most pressing: "Check the quiche. Eat the broccoli today." */
fun summary(items: List<UseSoonItem>, today: LocalDate = today()): String {
    fun names(some: List<UseSoonItem>) = joinNames(some.map { lowerFirst(it.name) }, 3)
    val past = items.filter { it.bestDay < today }
    val now = items.filter { it.bestDay == today }
    val pressing = listOfNotNull(
        if (past.isEmpty()) null else "Check the ${names(past)}.",
        if (now.isEmpty()) null else "Eat the ${names(now)} today.",
    )
    if (pressing.isNotEmpty()) return pressing.joinToString(" ")
    val (day, next) = groupByDay(items, today).entries.firstOrNull() ?: return ""
    return "Eat the ${names(next)} ${lowerFirst(day)}."
}

/** When something was bought or stored, and how long it's thought to last. */
fun aboutText(item: UseSoonItem, today: LocalDate = today()): String {
    fun long(day: LocalDate) = "${day.dayOfWeek.label} ${shortDate(day)}"
    val since = long(LocalDate.parse(item.since))
    val from = if (item.isBought) "Bought on $since${item.shopName?.let { " at $it" }.orEmpty()}." else "In the fridge since $since."
    val until = when {
        item.bestDay < today -> "It may be past its best, so check it first."
        item.bestDay == today -> "Probably best eaten today."
        else -> "Probably best eaten by ${long(item.bestDay)}."
    }
    return "$from $until"
}

/** What to find a recipe for, to use these up. Leftovers are already cooked. */
fun haves(items: List<UseSoonItem>): List<Have> =
    items.filter { it.recipeId == null }.map { item -> item.ingredientId?.let { Have.One(it) } ?: Have.Any(item.name.lowercase()) }
