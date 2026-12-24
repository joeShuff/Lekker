package app.lekker.client.recipes.ui

import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.lifecycle.SavedStateHandle
import app.lekker.client.ViewModelTest
import app.lekker.client.data.lekkerJson
import app.lekker.ingredients.IngredientDto
import app.lekker.recipes.RecipeInput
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
