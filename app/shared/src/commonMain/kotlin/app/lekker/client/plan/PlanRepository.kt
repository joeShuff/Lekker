package app.lekker.client.plan

import app.lekker.client.data.Cache
import app.lekker.client.data.Cached
import app.lekker.client.offline.AddMeal
import app.lekker.client.offline.DeleteMeal
import app.lekker.client.offline.EditMeal
import app.lekker.client.offline.MoveMeal
import app.lekker.client.offline.Outbox
import app.lekker.client.offline.save
import app.lekker.plan.LastEaten
import app.lekker.plan.MealDto
import app.lekker.plan.MealInput
import app.lekker.plan.MealPatch
import app.lekker.plan.PlannedIngredient
import app.lekker.stock.StockItemDto
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateRange

private const val TOPIC = "plan"

/** The meal plan part of the server's API. */
class PlanRepository(private val cache: Cache, private val outbox: Outbox) {
    fun meals(days: LocalDateRange): Cached<List<MealDto>> = cache.of("/api/meal-plan?from=${days.start}&to=${days.endInclusive}", TOPIC)

    fun lastEaten(): Cached<List<LastEaten>> = cache.of("/api/meal-plan/last-eaten", TOPIC)

    /** Each time a recipe was eaten, newest first. */
    fun history(recipeId: Long): Cached<List<MealDto>> = cache.of("/api/meal-plan/history?recipeId=$recipeId", TOPIC)

    /** What [meals] on these days need, added together. */
    fun ingredients(days: LocalDateRange, meals: List<MealDto>): Cached<List<PlannedIngredient>> {
        val ids = meals.joinToString(",") { it.id.toString() }
        return cache.of("/api/meal-plan/ingredients?from=${days.start}&to=${days.endInclusive}&meals=$ids", TOPIC)
    }

    /** Moves a meal to another day. With [swap], the meals in its way take its place. */
    fun move(meal: MealDto, day: LocalDate, swap: Boolean) = outbox.send(MoveMeal(meal, day.toString(), swap))

    /** Plans a meal. Its [name], photo and recipe are for showing it until the server answers. */
    suspend fun add(input: MealInput, name: String, coverPhotoId: Long?, recipeId: Long? = input.recipeId): MealDto {
        val row = input.toMeal(name, coverPhotoId, recipeId)
        return outbox.save(AddMeal(input, row), likely = row)
    }

    suspend fun edit(meal: MealDto, patch: MealPatch) {
        outbox.save(EditMeal(meal, patch))
    }

    /** Marks a meal as eaten, or not. One from the freezer comes out of [stock]. */
    suspend fun setDone(meal: MealDto, done: Boolean, stock: List<StockItemDto> = emptyList()): MealDto {
        val change = meal.eaten(done, stock)
        return outbox.save(change, likely = change.row)
    }

    suspend fun remove(meal: MealDto) {
        outbox.save(DeleteMeal(meal))
    }
}
