package app.lekker.client.recipes.domain

import app.lekker.plan.PlannedIngredient
import app.lekker.recipes.RecipeDetail
import app.lekker.recipes.RecipeSummary
import kotlin.math.ceil

/** Its ingredients to shop for, scaled to [servings], without knowing what's in stock. An ingredient on two lines is added together. */
fun RecipeDetail.toShopFor(servings: Int): List<PlannedIngredient> =
    ingredients.groupBy { Triple(it.ingredientId, it.unit, it.madeFrom?.recipeId) }.values.map { lines ->
        val line = lines.first()
        val amounts = lines.mapNotNull { it.amount }
        PlannedIngredient(
            line.ingredientId,
            line.name,
            amount = if (amounts.isEmpty()) null else amounts.sum() * servings / this.servings,
            unit = line.unit,
            recipes = listOf(name),
            recipeIds = listOf(id),
            optional = lines.all { it.optional },
            madeFrom = line.madeFrom,
        )
    }

/** What this recipe says about [ingredient], and any other recipes that need it. */
fun RecipeDetail.shoppingNote(ingredient: PlannedIngredient): String? {
    val notes = ingredients.filter { it.ingredientId == ingredient.ingredientId }.mapNotNull { line -> line.note?.ifBlank { null } }
    val others = if (ingredient.recipes.any { it != name }) "for ${ingredient.recipes.joinToString(", ")}" else null
    return (notes + listOfNotNull(others)).joinToString(" · ").ifEmpty { null }
}

/** Servings to open a recipe at, enough to cover [needed]. */
fun wholeServings(needed: Double): Int = ceil(needed - 0.01).toInt().coerceAtLeast(1)

fun RecipeDetail.summary() = RecipeSummary(id, name, description, photoIds.firstOrNull(), servings, totalMinutes, tags, updatedAt)
