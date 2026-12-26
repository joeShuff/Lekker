package app.lekker.client.recipes.domain

import app.lekker.recipes.RecipeSummary
import app.lekker.recipes.RecipeUses

/** A recipe with a certain ingredient in it. */
data class RecipeUsing(val recipe: RecipeSummary, /** Whether it works without the ingredient. */ val optional: Boolean)

/** The recipes the ingredient list counts, so not one that only uses it through another recipe. */
fun recipesUsing(ingredientId: Long, recipes: List<RecipeSummary>, uses: List<RecipeUses>): List<RecipeUsing> {
    val usesOf = uses.associateBy { it.recipeId }
    return recipes.mapNotNull { recipe ->
        val its = usesOf[recipe.id] ?: return@mapNotNull null
        when (ingredientId) {
            in its.needed -> RecipeUsing(recipe, optional = false)
            in its.forMaking -> null
            in its.optional -> RecipeUsing(recipe, optional = true)
            else -> null
        }
    }
}

/** "1 recipe" or "3 recipes". */
fun recipeCount(count: Int) = if (count == 1) "1 recipe" else "$count recipes"
