package app.lekker.client.plan.domain

import app.lekker.client.domain.fullMonth
import app.lekker.client.domain.today
import app.lekker.plan.NightKind
import app.lekker.plan.SuggestedMeal
import app.lekker.plan.SuggestionReason
import kotlinx.datetime.LocalDate

val SuggestedMeal.day: LocalDate get() = LocalDate.parse(date)

val NightKind.label: String get() = name.lowercase().replaceFirstChar { it.uppercase() }

/** Why a dinner was suggested, in a few words. */
fun reasonText(meal: SuggestedMeal, today: LocalDate = today()): String {
    fun date(iso: String?) = iso?.let(LocalDate::parse)?.let { if (it.year == today.year) "${it.day} ${it.month.fullMonth}" else "${it.month.fullMonth} ${it.year}" }
    fun month(iso: String?) = iso?.let(LocalDate::parse)?.let { "${it.month.fullMonth} ${it.year}" }
    return when (meal.reason) {
        SuggestionReason.FREEZER -> "From the freezer" + date(meal.frozenOn)?.let { ", put away $it" }.orEmpty()
        SuggestionReason.FAVOURITE -> "Old favourite: had ${meal.timesEaten} times" + month(meal.lastEaten)?.let { ", last in $it" }.orEmpty()
        SuggestionReason.NEW -> "You haven't had this yet"
        SuggestionReason.REGULAR -> "Regular" + date(meal.lastEaten)?.let { ", last had $it" }.orEmpty()
    }
}
