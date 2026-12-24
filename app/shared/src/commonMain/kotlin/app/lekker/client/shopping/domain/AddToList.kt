package app.lekker.client.shopping.domain

import app.lekker.ingredients.IngredientDto
import app.lekker.shopping.ShoppingListSummary

/** Puts ingredients on a [ShoppingListSummary], looking as the server will make them: under their aisle, or to check first. */
class AddToList(private val shopping: ShoppingRepository) {
    suspend operator fun invoke(list: ShoppingListSummary, lines: List<ListLine>, library: List<IngredientDto>) {
        val rows = lines.map { line ->
            val ingredient = library.find { it.id == line.input.ingredientId }
            line.input.toItem(list.id, line.label).copy(
                categoryId = ingredient?.categoryId,
                categoryName = ingredient?.categoryName,
                checkIfNeeded = ingredient?.bulkStored == true && line.input.recipeId != null,
            )
        }
        shopping.addAll(list.id, lines.map { it.input }, rows)
    }
}
