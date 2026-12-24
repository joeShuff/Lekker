package app.lekker.client.recipes.domain

import app.lekker.client.shopping.domain.ListLine
import app.lekker.recipes.RecipeDetail
import app.lekker.recipes.RecipeSummary
import app.lekker.shopping.ShoppingItemInput

/** Its ingredients to buy, scaled to [servings]. */
fun RecipeDetail.listLines(servings: Int) = ingredients.map { line ->
    ListLine(
        key = line.id.toString(),
        label = line.name,
        detail = line.note,
        skipReason = if (line.optional) "Optional" else null,
        input = ShoppingItemInput(
            ingredientId = line.ingredientId,
            amount = line.amount?.let { it * servings / this.servings },
            unit = line.unit,
            recipeId = id,
        ),
    )
}

fun RecipeDetail.summary() = RecipeSummary(id, name, description, photoIds.firstOrNull(), servings, totalMinutes, tags, updatedAt)
