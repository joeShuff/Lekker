package app.lekker.client.offline.data

import app.lekker.client.plan.domain.moving
import app.lekker.client.stock.domain.using
import app.lekker.plan.DoneRequest
import app.lekker.plan.MealDto
import app.lekker.plan.MealInput
import app.lekker.plan.MealPatch
import app.lekker.plan.MoveRequest
import app.lekker.stock.StockItemDto
import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable

/** Plans a meal. [row] is how it'll probably look. */
@Serializable
data class AddMeal(val input: MealInput, val row: MealDto) : Change() {
    override val label get() = "Plan ${row.title}"
    override val added get() = listOf(row.id)
    override fun request() = Request("POST", "/api/meal-plan", json(input))
    override fun onMeals(meals: List<MealDto>, range: ClosedRange<String>) =
        if (row.date !in range || meals.any { it.id == row.id }) meals else meals + row
}

/** Moves a meal to another day. With [swap], that day's meals in the same slot go to the day it came from. */
@Serializable
data class MoveMeal(val meal: MealDto, val date: String, val swap: Boolean) : Change() {
    override val label get() = "Move ${meal.title}"
    override fun request() = Request("POST", "/api/meal-plan/${meal.id}/move", json(MoveRequest(date, swap)))

    override fun onMeals(meals: List<MealDto>, range: ClosedRange<String>): List<MealDto> {
        val now = meals.find { it.id == meal.id }
        if (now?.date == date) return meals // The server has moved it already.
        // It can come from a day that isn't shown.
        val all = if (now == null) meals + meal else meals
        return all.moving(now ?: meal, LocalDate.parse(date), swap).filter { it.date in range }
    }
}

/** Marks a meal as eaten, or not. [batchLeft] is what's left of the freezer batch it came from. */
@Serializable
data class MarkEaten(val meal: MealDto, val done: Boolean, val batchLeft: Double? = null) : Change() {
    override val label get() = "Mark ${meal.title} as ${if (done) "eaten" else "not eaten"}"

    /** The meal as it'll probably be. */
    val row get() = meal.copy(done = done)

    override fun request() = Request("POST", "/api/meal-plan/${meal.id}/done", json(DoneRequest(done)))
    override fun onMeals(meals: List<MealDto>, range: ClosedRange<String>) = meals.map { if (it.id == meal.id) it.copy(done = done) else it }
    override fun onStock(stock: List<StockItemDto>) =
        if (done && !meal.done && meal.stockItemId != null) stock.leaving(meal.stockItemId, batchLeft) else stock
}

/** Changes the fields of [meal] that are set in [patch]. */
@Serializable
data class EditMeal(val meal: MealDto, val patch: MealPatch) : Change() {
    override val label get() = "Change ${meal.title}"
    override fun request() = Request("PATCH", "/api/meal-plan/${meal.id}", json(patch))

    override fun onMeals(meals: List<MealDto>, range: ClosedRange<String>): List<MealDto> {
        // A new day can bring it into the days shown, or take it out of them.
        val all = if (patch.date == null || meals.any { it.id == meal.id }) meals else meals + meal
        return all.map { if (it.id == meal.id) edited(it) else it }.filter { it.id != meal.id || it.date in range }
    }

    private fun edited(old: MealDto) = old.copy(
        date = patch.date ?: old.date,
        slot = patch.slot ?: old.slot,
        title = patch.title ?: old.title,
        servings = patch.servings ?: old.servings,
        note = if (patch.note != null) patch.note.orNoNote() else old.note,
        comment = if (patch.comment != null) patch.comment.orNoNote() else old.comment,
        photoIds = patch.photoIds ?: old.photoIds,
    )
}

@Serializable
data class DeleteMeal(val meal: MealDto) : Change() {
    override val label get() = "Remove ${meal.title} from the plan"
    override fun request() = Request("DELETE", "/api/meal-plan/${meal.id}")
    override fun onMeals(meals: List<MealDto>, range: ClosedRange<String>) = meals.filter { it.id != meal.id }
}

/** Marks it as eaten, or not. One from the freezer takes its portions out of [stock]. */
fun MealDto.eaten(done: Boolean, stock: List<StockItemDto> = emptyList()): MarkEaten =
    MarkEaten(this, done, stock.find { it.id == stockItemId }?.using((servings ?: 1).toDouble())?.quantity)
