package app.lekker.client.recipes.ui

import app.lekker.client.ViewModelTest
import app.lekker.client.home
import app.lekker.client.joe
import app.lekker.client.shopping.ui.AddToListViewModel
import app.lekker.household.HouseholdFeatures
import app.lekker.plan.PlannedIngredient
import app.lekker.recipes.MadeFrom
import app.lekker.recipes.RecipeDetail
import app.lekker.recipes.RecipeIngredientDto
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RecipeShoppingViewModelTest : ViewModelTest() {
    private val roux = MadeFrom(12, "Curry roux", 4.0)
    private val recipe = RecipeDetail(
        1,
        "Katsu",
        servings = 4,
        ingredients = listOf(RecipeIngredientDto(1, 8, "Roux block", madeFrom = roux), RecipeIngredientDto(2, 9, "Rice")),
        createdAt = "",
        updatedAt = "",
    )
    private val block = PlannedIngredient(8, "Roux block", recipes = listOf("Katsu"), recipeIds = listOf(1), madeFrom = roux)
    private val rice = PlannedIngredient(9, "Rice", recipes = listOf("Katsu"), recipeIds = listOf(1), inStock = true)
    private val flour = PlannedIngredient(10, "Flour", recipes = listOf("Curry roux"), recipeIds = listOf(12))
    private val request = "GET /api/meal-plan/recipe-ingredients?recipeId=1&servings=4"

    private fun shopping() = RecipeShoppingViewModel(recipe, 4, server.app.koin.get(), server.session)

    @Test
    fun makesAnIngredientInsteadOfBuyingIt() = signedIn {
        server.answer(request, listOf(block, rice))
        server.answer("$request&make=12", listOf(block.copy(making = true), rice, flour))
        server.answer("GET /api/ingredients", emptyList<String>())
        val shopping = shopping()
        val adding = AddToListViewModel(server.app.koin.get(), server.app.koin.get(), server.app.koin.get())
        fun ticked() = shopping.lines.orEmpty().filter(adding::isTicked).map { it.label }
        // The recipe's own lines, until the server says what's in stock.
        assertEquals(listOf("Roux block", "Rice"), ticked())
        until { ticked() == listOf("Roux block") }
        adding.toggle(shopping.lines!!.last())
        assertEquals(listOf("Roux block", "Rice"), ticked())

        shopping.toBuy.make(12, true)
        assertTrue(shopping.toBuy.updating)
        assertEquals(listOf("Roux block", "Rice"), shopping.lines?.map { it.label })
        until { !shopping.toBuy.updating }
        assertEquals(listOf("Rice", "Flour"), ticked())
        assertEquals("for Curry roux", shopping.lines?.last()?.detail)

        shopping.toBuy.make(12, false)
        assertEquals(listOf("Roux block", "Rice"), ticked())
    }

    @Test
    fun buysWhatIsInStockWhenNobodyCanSeeTheStock() {
        server.me = joe.copy(households = listOf(home.copy(features = HouseholdFeatures(freezer = false))))
        signedIn {
            server.answer(request, listOf(block, rice))
            val shopping = shopping()
            until { !shopping.toBuy.updating && shopping.lines?.size == 2 }
            assertEquals(listOf(null, null), shopping.lines?.map { it.skipReason })
        }
    }

    @Test
    fun buysWithoutASignalButCannotMake() = signedIn {
        server.online = false
        val shopping = shopping()
        shopping.toBuy.make(12, true)
        until { shopping.toBuy.error != null }
        assertTrue(shopping.toBuy.updating)
        shopping.toBuy.make(12, false)
        assertNull(shopping.toBuy.error)
        assertFalse(shopping.toBuy.updating)
        assertEquals(listOf("Roux block", "Rice"), shopping.lines?.map { it.label })
    }
}
