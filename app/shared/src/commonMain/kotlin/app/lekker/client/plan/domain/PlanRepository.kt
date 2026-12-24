package app.lekker.client.plan.domain

import app.lekker.client.domain.Fetched
import app.lekker.plan.LastEaten
import app.lekker.plan.MealDto
import app.lekker.plan.MealInput
import app.lekker.plan.MealPatch
import app.lekker.plan.PlannedIngredient
import app.lekker.plan.SuggestRequest
import app.lekker.plan.SuggestedMeal
import app.lekker.stock.StockItemDto
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateRange

/** The meals that are planned, and those that have been eaten. */
interface PlanRepository {
    fun meals(days: LocalDateRange): Fetched<List<MealDto>>

    fun lastEaten(): Fetched<List<LastEaten>>

    /** Each time a recipe was eaten, newest first. */
    fun history(recipeId: Long): Fetched<List<MealDto>>

    /** What [meals] on these days need, added together. The recipes with an id in [making] are made too, so what they make isn't bought. */
    fun ingredients(days: LocalDateRange, meals: List<MealDto>, making: Set<Long>): Fetched<List<PlannedIngredient>>

    /** What one recipe needs for so many [servings], like [ingredients]. */
    fun recipeIngredients(recipeId: Long, servings: Int, making: Set<Long>): Fetched<List<PlannedIngredient>>

    /** Moves a meal to another day. With [swap], the meals in its way take its place. */
    fun move(meal: MealDto, day: LocalDate, swap: Boolean)

    /** Plans a meal. Its [name], photo and recipe are for showing it until the server answers. */
    suspend fun add(input: MealInput, name: String, coverPhotoId: Long?, recipeId: Long? = input.recipeId): MealDto

    /** Dinners for empty nights. Nothing is planned until they're added. */
    suspend fun suggest(request: SuggestRequest): List<SuggestedMeal>

    /** Plans several meals in one go. Unlike [add], it needs a connection. */
    suspend fun addAll(meals: List<MealInput>)

    suspend fun edit(meal: MealDto, patch: MealPatch)

    /** Marks a meal as eaten, or not. One from the freezer comes out of [stock]. */
    suspend fun setDone(meal: MealDto, done: Boolean, stock: List<StockItemDto> = emptyList()): MealDto

    suspend fun remove(meal: MealDto)
}
