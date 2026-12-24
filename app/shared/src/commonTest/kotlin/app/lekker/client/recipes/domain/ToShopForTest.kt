package app.lekker.client.recipes.domain

import app.lekker.recipes.MadeFrom
import app.lekker.recipes.RecipeDetail
import app.lekker.recipes.RecipeIngredientDto
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ToShopForTest {
    private val recipe = RecipeDetail(
        5,
        "Soup",
        servings = 4,
        ingredients = listOf(
            RecipeIngredientDto(1, 7, "Onion", amount = 1.0, note = "sliced"),
            RecipeIngredientDto(2, 9, "Butter", amount = 100.0, unit = "g", optional = true),
            RecipeIngredientDto(3, 7, "Onion", amount = 3.0, optional = true),
            RecipeIngredientDto(4, 8, "Salt"),
            RecipeIngredientDto(5, 6, "Stock", amount = 1.0, unit = "l", madeFrom = MadeFrom(12, "Chicken stock", 2.0)),
        ),
        createdAt = "",
        updatedAt = "",
    )

    @Test
    fun scalesAndAddsTogetherWhatToBuy() {
        val needed = recipe.toShopFor(servings = 6)
        assertEquals(listOf("Onion", "Butter", "Salt", "Stock"), needed.map { it.name })
        assertEquals(listOf(6.0, 150.0, null, 1.5), needed.map { it.amount })
        assertEquals(listOf(false, true, false, false), needed.map { it.optional })
        assertEquals(12, needed.last().madeFrom?.recipeId)
    }

    @Test
    fun saysWhatElseAnIngredientIsFor() {
        val (onion, butter) = recipe.toShopFor(4)
        assertEquals("sliced", recipe.shoppingNote(onion))
        assertNull(recipe.shoppingNote(butter))
        assertEquals("sliced · for Soup, Chicken stock", recipe.shoppingNote(onion.copy(recipes = listOf("Soup", "Chicken stock"))))
    }

    @Test
    fun opensARecipeForEnoughServings() = assertEquals(listOf(1, 2, 2, 3), listOf(0.2, 1.5, 2.001, 2.5).map(::wholeServings))
}
