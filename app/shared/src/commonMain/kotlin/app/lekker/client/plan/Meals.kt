package app.lekker.client.plan

import app.lekker.client.offline.MarkEaten
import app.lekker.client.offline.temporaryId
import app.lekker.client.stock.using
import app.lekker.client.ui.dayLabel
import app.lekker.client.ui.shortDate
import app.lekker.plan.MealDto
import app.lekker.plan.MealInput
import app.lekker.stock.StockItemDto
import kotlinx.datetime.LocalDate

/** "Dinner". The slots themselves are in SLOTS, shared with the server. */
fun slotLabel(slot: String) = slot.replaceFirstChar { it.uppercase() }

val MealDto.day: LocalDate get() = LocalDate.parse(date)

/** A meal counts as eaten once it's marked done or its day has passed. */
fun MealDto.isEaten(today: LocalDate) = done || day < today

/** Whether planning it means buying ingredients: not one from the freezer, or one that's been eaten. */
fun MealDto.needsShopping() = recipeId != null && stockItemId == null && !done

/** Marks it as eaten, or not. One from the freezer takes its portions out of [stock]. */
fun MealDto.eaten(done: Boolean, stock: List<StockItemDto> = emptyList()): MarkEaten =
    MarkEaten(this, done, stock.find { it.id == stockItemId }?.using((servings ?: 1).toDouble())?.quantity)

/** Moves a meal to [day]. With [swap], the meals in the same slot that day go to the day it came from. */
fun List<MealDto>.moving(meal: MealDto, day: LocalDate, swap: Boolean): List<MealDto> = map {
    when {
        it.id == meal.id -> it.copy(date = day.toString())
        // Only those that were there before: the same answer when the server has already moved them.
        swap && it.date == day.toString() && it.slot == meal.slot -> it.copy(date = meal.date)
        else -> it
    }
}

/** A day in the middle of a sentence: "today", but "Monday". */
fun dayInSentence(day: LocalDate, today: LocalDate) =
    dayLabel(day, today).let { if (it == "Today" || it == "Tomorrow" || it == "Yesterday") it.lowercase() else it }

/** "Thursday 24 Dec". */
fun fullDay(day: LocalDate, today: LocalDate) = "${dayLabel(day, today)} ${shortDate(day)}"

/** How a planned meal will probably look, until the server says. */
fun MealInput.toMeal(name: String, coverPhotoId: Long?, recipeId: Long? = this.recipeId) = MealDto(
    id = temporaryId(),
    date = date,
    slot = slot,
    title = name,
    recipeId = recipeId,
    stockItemId = stockItemId,
    coverPhotoId = coverPhotoId,
    servings = servings,
    done = done,
)
