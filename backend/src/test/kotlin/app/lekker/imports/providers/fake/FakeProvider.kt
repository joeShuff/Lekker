package app.lekker.imports.providers.fake

import app.lekker.imports.ImportAction
import app.lekker.imports.ImportField
import app.lekker.imports.ImportInput
import app.lekker.imports.ImportProblem
import app.lekker.imports.ImportProvider
import app.lekker.imports.ImportSink
import app.lekker.imports.MealDraft
import app.lekker.imports.RecipeDraft
import app.lekker.imports.ShowWhen
import app.lekker.recipes.RecipeIngredientInput
import app.lekker.recipes.RecipeInput

/**
 * A provider that only exists in tests, found by the same scan as the real ones. Its "history"
 * action sends recipes and meals described in its text fields: "id:Name" pairs and
 * "id:date:slot:recipeId-or-name" meals, separated by semicolons.
 */
class FakeProvider : ImportProvider {
    override val id = "fake"
    override val name = "Fake"
    override val description = "Test data"
    override val icon = "flask"
    override val actions = listOf<ImportAction>(History)

    object History : ImportAction {
        override val id = "history"
        override val name = "History"
        override val description = "Recipes and meals from text"
        override val fields = listOf(
            ImportField.Checkbox("recipes", "Import recipes", default = true),
            ImportField.Text("recipeList", "Recipes", showWhen = ShowWhen("recipes", "true")),
            ImportField.Text("meals", "Meals"),
            ImportField.Text("fail", "Fail with"),
        )

        override suspend fun run(input: ImportInput, out: ImportSink) {
            input.text("fail")?.let { throw ImportProblem(it) }
            if (input.bool("recipes")) {
                input.text("recipeList")?.split(';')?.forEach { pair ->
                    val (id, name) = pair.split(':')
                    out.recipe(RecipeDraft(id, RecipeInput(name, ingredients = listOf(RecipeIngredientInput(name = "Onion", amount = 1.0)))))
                }
            }
            input.text("meals")?.split(';')?.forEach { m ->
                val (id, date, slot, recipe) = m.split(':')
                val byId = recipe.all(Char::isDigit)
                out.meal(MealDraft(
                    externalId = id, date = date, slot = slot, title = if (byId) "Meal $id" else recipe,
                    recipeExternalId = recipe.takeIf { byId }, recipeName = recipe.takeIf { !byId }, comment = "Lovely",
                ))
            }
            out.warn("Fake warning")
        }
    }
}
