package app.lekker.client.manage.ui

import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.lifecycle.SavedStateHandle
import app.lekker.client.ViewModelTest
import app.lekker.ingredients.CategoryDto
import app.lekker.ingredients.IngredientDto
import app.lekker.shopping.ShoppingListSummary
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ManageViewModelsTest : ViewModelTest() {
    private val koin = server.app.koin
    private val rice = IngredientDto(1, "Rice", categoryId = 7, bulkStored = true)
    private val tomato = IngredientDto(2, "Tomato", pluralName = "Tomatoes", categoryId = 8)
    private val tomatoe = IngredientDto(3, "Tomatoe")

    private fun answerIngredients() {
        server.answer("GET /api/ingredients", listOf(rice, tomato, tomatoe))
        server.answer("GET /api/categories", listOf(CategoryDto(7, "Pasta and rice", 0), CategoryDto(8, "Fruit and veg", 1)))
    }

    @Test
    fun filtersIngredients() = signedIn {
        answerIngredients()
        val viewModel = IngredientsViewModel(koin.get(), koin.get(), server.session, SavedStateHandle())
        until { viewModel.shown.size == 3 && viewModel.filters.size == 5 }
        viewModel.filter = IngredientFilter.BulkStored
        assertEquals(listOf(rice), viewModel.shown)
        viewModel.filter = IngredientFilter.InAisle(8)
        assertEquals(listOf(tomato), viewModel.shown)
        viewModel.filter = IngredientFilter.NoAisle
        viewModel.search.setTextAndPlaceCursorAtEnd("rice")
        assertEquals(emptyList(), viewModel.shown)
    }

    @Test
    fun mergesOnlyIntoAnotherIngredient() = signedIn {
        answerIngredients()
        server.answers["POST /api/ingredients/3/merge"] = "{}"
        val viewModel = IngredientViewModel(tomatoe, koin.get(), koin.get())
        until { viewModel.otherNames == listOf("Rice", "Tomato") }
        viewModel.mergeName.setTextAndPlaceCursorAtEnd("Tomatoe")
        assertNull(viewModel.mergeInto)
        viewModel.mergeName.setTextAndPlaceCursorAtEnd("tomato ")
        viewModel.merge()
        until { viewModel.saving.done }
        assertEquals("""{"intoId":2}""", server.bodies["POST /api/ingredients/3/merge"])
    }

    @Test
    fun keepsTheLastList() = signedIn {
        val list = ShoppingListSummary(1, "Shopping")
        server.answer("GET /api/shopping-lists", listOf(list))
        server.answers["GET /api/shops"] = "[]"
        val viewModel = ListViewModel(list, koin.get())
        until { server.requests.any { it == "GET /api/shops" } }
        assertNull(viewModel.deleteQuestion)
    }
}
