package app.lekker.client.recipes.ui

import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.lifecycle.SavedStateHandle
import app.lekker.client.ViewModelTest
import app.lekker.client.recipes.domain.Have
import app.lekker.ingredients.IngredientDto
import app.lekker.recipes.RecipeSummary
import app.lekker.recipes.RecipeUses
import app.lekker.stock.StockItemDto
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class FindRecipesViewModelTest : ViewModelTest() {
    private fun stored(id: Long, name: String) = StockItemDto(id, 1, "Fridge", "fridge", name, ingredientId = id, quantity = 1.0, addedAt = "")

    @Test
    fun findsRecipesForWhatIsAtHome() = signedIn {
        server.answer("GET /api/recipes", listOf(RecipeSummary(1, "Pie", servings = 4, updatedAt = ""), RecipeSummary(2, "Soup", servings = 4, updatedAt = "")))
        server.answer("GET /api/recipe-ingredients", listOf(RecipeUses(1, listOf(5, 6)), RecipeUses(2, listOf(5))))
        server.answer("GET /api/ingredients", listOf(IngredientDto(5, "Leek"), IngredientDto(6, "Cream"), IngredientDto(7, "Squid")))
        server.answer("GET /api/stock", listOf(stored(6, "Cream"), stored(7, "Squid")))
        val koin = server.app.koin
        val viewModel = FindRecipesViewModel(emptyList(), koin.get(), koin.get(), koin.get(), SavedStateHandle())
        until { !viewModel.loading && viewModel.stored.isNotEmpty() }
        // No recipe uses squid.
        assertEquals(listOf("Cream"), viewModel.stored.map { it.name })
        viewModel.search.setTextAndPlaceCursorAtEnd("leeks")
        assertEquals(listOf("Leek"), viewModel.options.map { it.label })
        viewModel.search.setTextAndPlaceCursorAtEnd("lee")
        viewModel.addFirst()
        assertFalse(viewModel.typing)
        assertEquals(listOf(1 to listOf("Soup", "Pie")), viewModel.found.map { (uses, matches) -> uses to matches.map { it.recipe.name } })
        viewModel.add(Have.One(6))
        assertEquals(listOf(2 to listOf("Pie"), 1 to listOf("Soup")), viewModel.found.map { (uses, matches) -> uses to matches.map { it.recipe.name } })
        assertEquals(emptyList(), viewModel.stored)
        viewModel.remove(Have.One(5))
        assertEquals(listOf("Cream"), viewModel.haves.map(viewModel::name))
    }
}
