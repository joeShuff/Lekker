package app.lekker.client.recipes.ui

import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.text.style.TextOverflow
import app.lekker.client.resources.Res
import app.lekker.client.resources.ic_recipes
import app.lekker.client.ui.LocalNavigator
import app.lekker.client.ui.RecipeRoute
import app.lekker.client.ui.components.Empty
import app.lekker.client.ui.components.ErrorText
import app.lekker.client.ui.components.Page
import app.lekker.client.ui.components.PageList
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

/** The recipes with this ingredient in them. */
@Composable
fun IngredientRecipesScreen(ingredientId: Long, viewModel: IngredientRecipesViewModel = koinViewModel { parametersOf(ingredientId) }) {
    val navigator = LocalNavigator.current
    val name = viewModel.ingredient
    Page({ Text(if (name == null) "Recipes" else "Recipes with $name", maxLines = 1, overflow = TextOverflow.Ellipsis) }, back = navigator::back) { padding ->
        PageList(padding) {
            if (viewModel.error != null) item(key = "error") { ErrorText(viewModel.error) }
            if (viewModel.loading) {
                if (viewModel.error == null) item(key = "loading") { CircularProgressIndicator() }
                return@PageList
            }
            val found = viewModel.found
            if (found.isEmpty()) {
                item(key = "none") { Empty(Res.drawable.ic_recipes, if (name == null) "Ingredient not found" else "No recipes use this") }
            }
            items(found, key = { it.recipe.id }) { (recipe, optional) ->
                RecipeRow(recipe, { navigator.open(RecipeRoute(recipe.id)) }) { if (optional) Faint("Optional") }
            }
        }
    }
}
