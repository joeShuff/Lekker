package app.lekker

import app.lekker.ingredients.IngredientDto
import app.lekker.recipes.RecipeDetail
import app.lekker.recipes.StepLinks
import kotlin.test.Test
import kotlin.test.assertEquals

class StepLinksTest {
    private val lines = listOf(StepLinks.Line(7, "Onion", "Onions"), StepLinks.Line(9, "Butter", null))

    @Test
    fun `written links become stored links`() {
        assertEquals("Fry the {{ingredient:7}} in {{ingredient:9|50|g}}.", StepLinks.resolve("Fry the {{onions}} in {{Butter|50 g}}.", lines))
        assertEquals("Add {{ingredient:9|0.5|tbsp}}", StepLinks.resolve("Add {{ butter | ½ tbsp }}", lines))
    }

    @Test
    fun `stored links survive a save and unknown names become plain text`() {
        assertEquals("{{ingredient:9|50|g}} and {{ingredient:7}}", StepLinks.resolve("{{ingredient:9|50|g}} and {{ingredient:7}}", lines))
        assertEquals("Add 2 tbsp Sugar and salt", StepLinks.resolve("Add {{Sugar|2 tbsp}} and {{salt}}", lines))
        assertEquals("Add 50 g", StepLinks.resolve("Add {{ingredient:99|50|g}}", lines))
    }

    @Test
    fun `retarget only touches that ingredient`() {
        assertEquals("{{ingredient:3}} {{ingredient:3|1|g}} {{ingredient:12}}", StepLinks.retarget("{{ingredient:1}} {{ingredient:1|1|g}} {{ingredient:12}}", 1, 3))
    }

    @Test
    fun `saving a recipe links steps and merging keeps the links`() = lekkerTest {
        val joe = signedIn()
        val r = joe.postJson<RecipeDetail>("/api/recipes", bolognese(
            "steps" to listOf(mapOf("text" to "Brown {{beef mince}}, then add half the {{Onion|0.5 pc}}.")),
        ))
        val mince = r.ingredients.first { it.name == "Beef mince" }.ingredientId
        val onion = r.ingredients.first { it.name == "Onion" }.ingredientId
        assertEquals("Brown {{ingredient:$mince}}, then add half the {{ingredient:$onion|0.5|pc}}.", r.steps.single().text)

        val onions = joe.postJson<IngredientDto>("/api/ingredients", obj("name" to "Brown onion"))
        joe.postJson<IngredientDto>("/api/ingredients/$onion/merge", obj("intoId" to onions.id))
        val after = joe.getJson<RecipeDetail>("/api/recipes/${r.id}")
        assertEquals("Brown {{ingredient:$mince}}, then add half the {{ingredient:${onions.id}|0.5|pc}}.", after.steps.single().text)
    }
}
