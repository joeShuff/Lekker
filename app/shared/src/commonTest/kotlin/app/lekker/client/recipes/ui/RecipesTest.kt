package app.lekker.client.recipes.ui

import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import app.lekker.client.recipes.domain.listLines
import app.lekker.recipes.RecipeDetail
import app.lekker.recipes.RecipeIngredientDto
import app.lekker.recipes.RecipeSummary
import kotlin.test.Test
import kotlin.test.assertEquals

class RecipesTest {
    private val onion = RecipeIngredientDto(1, 7, "onion", "onions", amount = 1.0)
    private val butter = RecipeIngredientDto(2, 9, "butter", amount = 100.0, unit = "g", optional = true)
    private val colours = lightColorScheme()

    private fun step(text: String, scale: Double = 1.0) = stepText(text, listOf(onion, butter), "metric", scale, colours) {}.text

    @Test
    fun splitsStepsIntoTextAndIngredients() {
        val expected = listOf(
            StepPart.Words("Fry "),
            StepPart.Ingredient(7),
            StepPart.Words(" in "),
            StepPart.Ingredient(9, 50.0, "g"),
            StepPart.Words("."),
        )
        assertEquals(expected, parseStep("Fry {{ingredient:7}} in {{ingredient:9|50|g}}."))
        assertEquals(listOf(StepPart.Ingredient(7, 2.0)), parseStep("{{ingredient:7|2|}}"))
    }

    @Test
    fun scalesTheIngredientsInAStep() {
        assertEquals("Fry 1 onion in 50g butter.", step("Fry {{ingredient:7}} in {{ingredient:9|50|g}}."))
        assertEquals("Fry 2 onions in 100g butter.", step("Fry {{ingredient:7}} in {{ingredient:9|50|g}}.", scale = 2.0))
    }

    @Test
    fun timesInAStepCanBeTapped() {
        val text = stepText("**Fry** {{ingredient:7}} for 5 to 10 mins", listOf(onion), "metric", 1.0, colours) {}
        assertEquals("Fry 1 onion for  5 to 10 mins", text.text)
        assertEquals(" 5 to 10 mins", text.getLinkAnnotations(0, text.length).single().let { text.text.substring(it.start, it.end) })
        assertEquals("Fry onion for 5 mins", stepSummary("**Fry** {{ingredient:7}}\nfor 5 mins", listOf(onion)))
    }

    @Test
    fun readsTheMarkdownRecipesUse() {
        val text = buildAnnotatedString { appendRichText("**Marinate**\nMix *well*, see [here](https://example.com).", colours) }
        assertEquals("Marinate\nMix well, see here.", text.text)
        assertEquals(FontWeight.Bold, text.spanStyles.first { it.start == 0 }.item.fontWeight)
        assertEquals("well", text.spanStyles.first { it.item.fontStyle == FontStyle.Italic }.let { text.text.substring(it.start, it.end) })
        assertEquals("here", text.getLinkAnnotations(0, text.length).single().let { text.text.substring(it.start, it.end) })
    }

    @Test
    fun findsAndSortsRecipes() {
        fun recipe(id: Long, name: String, vararg tags: String) = RecipeSummary(id, name, servings = 4, tags = tags.toList(), updatedAt = "")
        val all = listOf(recipe(1, "Apple pie", "pudding"), recipe(2, "Chilli", "dinner"), recipe(3, "Pizza", "dinner"))
        assertEquals(listOf(1L), all.matching(" PIE", null).map { it.id })
        assertEquals(listOf(1L), all.matching("pudd", null).map { it.id })
        assertEquals(listOf(2L, 3L), all.matching("", "dinner").map { it.id })
        assertEquals(listOf(3L, 1L, 2L), all.longestSinceEaten(mapOf(1L to "2026-12-01", 3L to "2026-11-01")).map { it.id })
    }

    @Test
    fun scalesWhatToBuy() {
        val recipe = RecipeDetail(5, "Soup", servings = 4, ingredients = listOf(onion, butter), createdAt = "", updatedAt = "")
        val lines = recipe.listLines(servings = 6)
        assertEquals(listOf<Double?>(1.5, 150.0), lines.map { it.input.amount })
        assertEquals(listOf(null, "Optional"), lines.map { it.skipReason })
    }

    @Test
    fun namesFilesAfterTheRecipe() {
        assertEquals("Mac cheese", fileName("Mac / cheese?"))
        assertEquals("Crème brûlée", fileName(" Crème brûlée. "))
        assertEquals("Recipe", fileName("???"))
    }
}
