package app.lekker.client.recipes.ui

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.ui.text.TextRange
import app.lekker.client.ui.components.moved
import app.lekker.client.ui.components.string
import app.lekker.ingredients.ParsedLineDto
import app.lekker.recipes.MadeFrom
import app.lekker.recipes.MadeFromInput
import app.lekker.recipes.RecipeDetail
import app.lekker.recipes.RecipeIngredientDto
import app.lekker.recipes.RecipeStepDto
import kotlin.test.Test
import kotlin.test.assertEquals

class RecipeFormTest {
    @Test
    fun writesLinksAsNames() {
        val names = mapOf(12L to "Butter")
        assertEquals("Melt {{Butter}}", toWritten("Melt {{ingredient:12}}", names))
        assertEquals("Melt {{Butter|100 g}}, add {{Butter|2}}", toWritten("Melt {{ingredient:12|100|g}}, add {{ingredient:12|2|}}", names))
        assertEquals("Melt {{ingredient:9}}", toWritten("Melt {{ingredient:9}}", names))
        assertEquals("Melt 100 g Butter, add Butter", readable("Melt {{Butter|100 g}}, add {{Butter}}"))
    }

    @Test
    fun putsALinkAtTheCursor() {
        fun insert(text: String, at: Int) = TextFieldState(text, TextRange(at)).apply { insertLink("Butter") }
        assertEquals("Melt {{Butter}}", insert("Melt", 4).string)
        assertEquals("Melt {{Butter}}, then stir", insert("Melt , then stir", 5).string)
        assertEquals("Melt {{Butter}} slowly", insert("Melt slowly", 5).string)
        assertEquals(TextRange(16), insert("Melt slowly", 5).selection)
        assertEquals("{{Butter}}", insert("", 0).string)
    }

    @Test
    fun keepsEverythingInARecipe() {
        val dairy = MadeFrom(7, "Home-made butter", 1.5)
        val recipe = RecipeDetail(
            1, "Toast", servings = 2, createdAt = "", updatedAt = "",
            ingredients = listOf(RecipeIngredientDto(5, 12, "Butter", amount = 10.0, unit = "g", section = "Top", optional = true, madeFrom = dairy)),
            steps = listOf(RecipeStepDto(8, "Spread {{ingredient:12}}", minutes = 1, photoId = 3)),
        )
        val rows = recipe.toRows()
        assertEquals(IngredientRow(1, "Butter", 10.0, "g", section = "Top", optional = true, madeFrom = dairy), rows.ingredients.single())
        assertEquals(MadeFromInput(7, 1.5), rows.ingredients.single().toInput().madeFrom)
        assertEquals(StepRow(2, "Spread {{Butter}}", 1, 3), rows.steps.single())
        assertEquals(3, rows.nextKey())
    }

    @Test
    fun addsMovesAndTidiesRows() {
        val pasted = RecipeRows(steps = listOf(StepRow(4), StepRow(5, photoId = 1)))
            .plus(listOf(ParsedLineDto(1.0, "tbsp", "oil", null, null), ParsedLineDto(null, null, "salt", "to taste", 7)))
        assertEquals(listOf(6, 7), pasted.ingredients.map { it.key })
        assertEquals(listOf(5), pasted.tidied().steps.map { it.key })
        assertEquals(emptyList(), pasted.with(pasted.ingredients[0].copy(name = " ")).tidied().ingredients.filter { it.key == 6 })
        assertEquals(listOf("b", "c", "a"), listOf("a", "b", "c").moved(0, 2))
        assertEquals(listOf("c", "a", "b"), listOf("a", "b", "c").moved(2, 0))
    }
}
