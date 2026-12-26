package app.lekker.client.recipes.ui

import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.lifecycle.SavedStateHandle
import app.lekker.client.ViewModelTest
import app.lekker.client.data.lekkerJson
import app.lekker.ingredients.IngredientDto
import app.lekker.recipes.MadeFromInput
import app.lekker.recipes.RecipeInput
import app.lekker.recipes.RecipeSummary
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RecipeEditorTest : ViewModelTest() {
    private val butter = IngredientDto(1, "Butter", defaultUnit = "g")

    @Test
    fun keepsWhatIsTypedAndDropsEmptyRows() {
        val editor = RecipeEditor(null, SavedStateHandle())
        assertFalse(editor.changed)
        editor.addIngredient()
        editor.typeIngredient(editor.openIngredient!!.key, "butter", "50", "", "Sauce", listOf(butter))
        assertEquals("g", editor.openIngredient?.unit)
        assertTrue(editor.changed)

        // The next one starts in the same section, and goes if nothing is typed.
        editor.addIngredient()
        assertEquals("Sauce", editor.openIngredient?.section)
        editor.closeRow()
        assertNull(editor.openIngredient)
        assertEquals(listOf("butter"), editor.rows.ingredients.map { it.name })
    }

    @Test
    fun linksAnIngredientToTheRecipeItIsMadeFrom() {
        val editor = RecipeEditor(null, SavedStateHandle())
        editor.addIngredient()
        val key = editor.openIngredient!!.key
        editor.makeFrom(RecipeSummary(12, "Curry roux", servings = 8, updatedAt = ""))
        editor.typeMadeFrom(key, "2.5")
        editor.typeMadeFrom(key, "")
        val sent = editor.toInput().ingredients.single()
        assertEquals("Curry roux" to MadeFromInput(12, 2.5), sent.name to sent.madeFrom)

        // It keeps its own name if it has one.
        editor.typeIngredient(key, "Roux block", "", "", "", emptyList())
        editor.makeFrom(RecipeSummary(13, "Roux", servings = 4, updatedAt = ""))
        assertEquals("Roux block", editor.openIngredient?.name)
        editor.changeIngredient(key) { it.copy(madeFrom = null) }
        editor.typeMadeFrom(key, "3")
        assertNull(editor.toInput().ingredients.single().madeFrom)
    }

    @Test
    fun savesANewRecipe() = signedIn {
        server.answers["GET /api/ingredients"] = "[]"
        server.answers["POST /api/recipes"] = """{"id":9,"name":"Toast","servings":2,"createdAt":"","updatedAt":""}"""
        val koin = server.app.koin
        val viewModel = RecipeEditViewModel(0, koin.get(), koin.get(), koin.get(), SavedStateHandle())
        assertFalse(viewModel.ready)
        assertTrue(viewModel.leave())
        viewModel.editor!!.name.setTextAndPlaceCursorAtEnd("Toast")
        viewModel.editor!!.servings.setTextAndPlaceCursorAtEnd("2")
        assertFalse(viewModel.leave())
        viewModel.save()
        until { viewModel.savedId == 9L }
        val sent = lekkerJson.decodeFromString<RecipeInput>(server.bodies.getValue("POST /api/recipes"))
        assertEquals("Toast" to 2, sent.name to sent.servings)
    }
}
