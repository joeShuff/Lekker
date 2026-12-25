package app.lekker.client.recipes.domain

import app.lekker.client.domain.today
import app.lekker.client.plan.domain.PlanRepository
import app.lekker.client.plan.domain.day
import app.lekker.client.plan.domain.needsShopping
import app.lekker.plan.MealDto
import app.lekker.plan.MealInput
import app.lekker.recipes.RecipeDetail

/** Puts a recipe that was made today in the plan as eaten: the meal it's already [planned] for, or else a new one. */
class MarkMadeToday(private val plan: PlanRepository) {
    suspend operator fun invoke(recipe: RecipeDetail, servings: Int, planned: List<MealDto>): MealDto {
        val meal = planned.find { it.recipeId == recipe.id && it.day == today() && it.needsShopping() }
        if (meal != null) return plan.setDone(meal, true)
        val input = MealInput(today().toString(), recipeId = recipe.id, servings = servings, done = true)
        return plan.add(input, recipe.name, recipe.photoIds.firstOrNull())
    }
}
