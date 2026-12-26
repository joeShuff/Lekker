package app.lekker.client.plan.domain

import app.lekker.client.domain.Fetched
import app.lekker.plan.LastEaten
import app.lekker.plan.MealDto
import app.lekker.plan.MealInput
import app.lekker.plan.MealPatch
import app.lekker.plan.PlannedIngredient
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateRange

/** The meals that are planned, and those that have been eaten. */
interface PlanRepository {
    fun meals(days: LocalDateRange): Fetched<List<MealDto>>

    fun lastEaten(): Fetched<List<LastEaten>>

    /** Each time a recipe was eaten, newest first. */
    fun history(recipeId: Long): Fetched<List<MealDto>>

    /** What [meals] on these days need, added together. */
    fun ingredients(days: LocalDateRange, meals: List<MealDto>): Fetched<List<PlannedIngredient>>

    /** Moves one of the meals on the [shown] days to another day, straight away. With [swap], the meals in its way take its place. */
    fun move(shown: LocalDateRange, meal: MealDto, day: LocalDate, swap: Boolean)

    suspend fun add(input: MealInput): MealDto

    suspend fun edit(id: Long, patch: MealPatch)

    /** Marks a meal as eaten, or not. One from the freezer comes out of there. */
    suspend fun setDone(id: Long, done: Boolean): MealDto

    suspend fun remove(id: Long)
}
