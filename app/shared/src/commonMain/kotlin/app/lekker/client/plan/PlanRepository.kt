package app.lekker.client.plan

import app.lekker.client.data.Cache
import app.lekker.client.data.Cached
import app.lekker.client.data.LekkerApi
import app.lekker.client.data.LiveUpdates
import app.lekker.plan.DoneRequest
import app.lekker.plan.LastEaten
import app.lekker.plan.MealDto
import app.lekker.plan.MealInput
import app.lekker.plan.MealPatch
import app.lekker.plan.MoveRequest
import app.lekker.plan.PlannedIngredient
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateRange

private const val TOPIC = "plan"

/** The meal plan part of the server's API. */
class PlanRepository(private val cache: Cache, private val api: LekkerApi, private val live: LiveUpdates) {
    fun meals(days: LocalDateRange): Cached<List<MealDto>> = cache.of("/api/meal-plan?from=${days.start}&to=${days.endInclusive}", TOPIC)

    fun lastEaten(): Cached<List<LastEaten>> = cache.of("/api/meal-plan/last-eaten", TOPIC)

    /** Each time a recipe was eaten, newest first. */
    fun history(recipeId: Long): Cached<List<MealDto>> = cache.of("/api/meal-plan/history?recipeId=$recipeId", TOPIC)

    /** What [meals] on these days need, added together. */
    fun ingredients(days: LocalDateRange, meals: List<MealDto>): Cached<List<PlannedIngredient>> {
        val ids = meals.joinToString(",") { it.id.toString() }
        return cache.of("/api/meal-plan/ingredients?from=${days.start}&to=${days.endInclusive}&meals=$ids", TOPIC)
    }

    /** Moves one of the [shown] meals to another day, straight away. With [swap], the meals in its way take its place. */
    fun move(shown: Cached<List<MealDto>>, meal: MealDto, day: LocalDate, swap: Boolean) = shown.change({ it.moving(meal, day, swap) }) {
        api.post<MealDto, MoveRequest>("/api/meal-plan/${meal.id}/move", MoveRequest(day.toString(), swap))
    }

    suspend fun add(input: MealInput): MealDto = api.post<MealDto, MealInput>("/api/meal-plan", input).also { live.changed(TOPIC) }

    suspend fun edit(id: Long, patch: MealPatch) {
        api.patch<MealDto, MealPatch>("/api/meal-plan/$id", patch)
        changedWithStock()
    }

    /** Marks a meal as eaten, or not. One from the freezer comes out of there. */
    suspend fun setDone(id: Long, done: Boolean): MealDto =
        api.post<MealDto, DoneRequest>("/api/meal-plan/$id/done", DoneRequest(done)).also { changedWithStock() }

    suspend fun remove(id: Long) {
        api.delete("/api/meal-plan/$id")
        changedWithStock()
    }

    private fun changedWithStock() {
        live.changed(TOPIC)
        live.changed("stock")
    }
}
