package app.lekker.client.recipes.ui

import androidx.lifecycle.ViewModel
import app.lekker.client.ingredients.domain.IngredientRepository
import app.lekker.client.recipes.domain.RecipeRepository
import app.lekker.client.recipes.domain.RecipeUsing
import app.lekker.client.recipes.domain.recipesUsing
import app.lekker.client.ui.watch

/** The recipes with one ingredient in them. */
class IngredientRecipesViewModel(private val ingredientId: Long, ingredients: IngredientRepository, recipes: RecipeRepository) : ViewModel() {
    private val fetchedIngredients = watch(ingredients.all())
    private val fetchedRecipes = watch(recipes.all())
    private val fetchedUses = watch(recipes.uses())

    val loading: Boolean get() = fetchedIngredients.value == null || fetchedRecipes.value == null || fetchedUses.value == null
    val error: String? get() = fetchedIngredients.error ?: fetchedRecipes.error ?: fetchedUses.error

    /** Null while loading, or when it has been deleted. */
    val ingredient: String? get() = fetchedIngredients.value?.find { it.id == ingredientId }?.name
    val found: List<RecipeUsing> get() = recipesUsing(ingredientId, fetchedRecipes.value.orEmpty(), fetchedUses.value.orEmpty())
}
