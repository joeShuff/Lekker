package app.lekker.client.plan.data

import app.lekker.client.data.Cache
import app.lekker.client.data.Cached
import app.lekker.client.data.LekkerApi
import app.lekker.client.data.LiveUpdates
import app.lekker.client.offline.data.AddMeal
import app.lekker.client.offline.data.DeleteMeal
import app.lekker.client.offline.data.EditMeal
import app.lekker.client.offline.data.MoveMeal
import app.lekker.client.offline.data.Outbox
import app.lekker.client.offline.data.eaten
import app.lekker.client.offline.data.save
import app.lekker.client.plan.domain.PlanRepository
import app.lekker.client.plan.domain.toMeal
import app.lekker.plan.LastEaten
import app.lekker.plan.MealDto
import app.lekker.plan.MealInput
import app.lekker.plan.MealPatch
import app.lekker.plan.MealsInput
import app.lekker.plan.PlannedIngredient
import app.lekker.plan.SuggestRequest
import app.lekker.plan.SuggestedMeal
import app.lekker.stock.StockItemDto
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateRange

private const val TOPIC = "plan"

/** The meal plan part of the server's API. */
class PlanRepositoryImpl(private val cache: Cache, private val api: LekkerApi, private val live: LiveUpdates, private val outbox: Outbox) : PlanRepository {
    override fun meals(days: LocalDateRange): Cached<List<MealDto>> = cache.of("/api/meal-plan?from=${days.start}&to=${days.endInclusive}", TOPIC)

    override fun lastEaten(): Cached<List<LastEaten>> = cache.of("/api/meal-plan/last-eaten", TOPIC)

    override fun history(recipeId: Long): Cached<List<MealDto>> = cache.of("/api/meal-plan/history?recipeId=$recipeId", TOPIC)

    override fun ingredients(days: LocalDateRange, meals: List<MealDto>, making: Set<Long>): Cached<List<PlannedIngredient>> {
        val ids = meals.joinToString(",") { it.id.toString() }
        return cache.of("/api/meal-plan/ingredients?from=${days.start}&to=${days.endInclusive}&meals=$ids${makeParam(making)}", TOPIC)
    }

    override fun recipeIngredients(recipeId: Long, servings: Int, making: Set<Long>): Cached<List<PlannedIngredient>> =
        cache.of("/api/meal-plan/recipe-ingredients?recipeId=$recipeId&servings=$servings${makeParam(making)}", TOPIC)

    private fun makeParam(making: Set<Long>) = if (making.isEmpty()) "" else "&make=${making.sorted().joinToString(",")}"

    override fun move(meal: MealDto, day: LocalDate, swap: Boolean): Unit = outbox.send(MoveMeal(meal, day.toString(), swap))

    override suspend fun add(input: MealInput, name: String, coverPhotoId: Long?, recipeId: Long?): MealDto {
        val row = input.toMeal(name, coverPhotoId, recipeId)
        return outbox.save(AddMeal(input, row), likely = row)
    }

    override suspend fun suggest(request: SuggestRequest): List<SuggestedMeal> = api.post("/api/meal-plan/suggest", request)

    override suspend fun addAll(meals: List<MealInput>) {
        api.post<Unit, MealsInput>("/api/meal-plan/bulk", MealsInput(meals))
        live.changed(TOPIC)
    }

    override suspend fun edit(meal: MealDto, patch: MealPatch) {
        outbox.save(EditMeal(meal, patch))
    }

    override suspend fun setDone(meal: MealDto, done: Boolean, stock: List<StockItemDto>): MealDto {
        val change = meal.eaten(done, stock)
        return outbox.save(change, likely = change.row)
    }

    override suspend fun remove(meal: MealDto) {
        outbox.save(DeleteMeal(meal))
    }
}
