package app.lekker.client.recipes.ui

import app.lekker.client.ViewModelTest
import app.lekker.ingredients.IngredientDto
import app.lekker.recipes.RecipeSummary
import app.lekker.recipes.RecipeUses
import kotlin.test.Test
import kotlin.test.assertEquals

class IngredientRecipesViewModelTest : ViewModelTest() {
    @Test
    fun listsTheRecipesThatHaveItThemselves() = signedIn {
        val names = listOf("Pie", "Soup", "Curry", "Salad")
        server.answer("GET /api/recipes", names.mapIndexed { i, name -> RecipeSummary(i + 1L, name, servings = 4, updatedAt = "") })
        server.answer("GET /api/ingredients", listOf(IngredientDto(5, "Butter"), IngredientDto(6, "Leek")))
        server.answer(
            "GET /api/recipe-ingredients",
            listOf(
                RecipeUses(1, needed = listOf(5, 6)),
                RecipeUses(2, needed = listOf(6), optional = listOf(5)),
                // Only in the roux that the curry can be made with.
                RecipeUses(3, optional = listOf(5), forMaking = listOf(5)),
                RecipeUses(4, needed = listOf(6)),
            ),
        )
        val viewModel = IngredientRecipesViewModel(5, server.app.koin.get(), server.app.koin.get())
        until { !viewModel.loading }
        assertEquals("Butter", viewModel.ingredient)
        assertEquals(listOf("Pie" to false, "Soup" to true), viewModel.found.map { it.recipe.name to it.optional })
    }
}
