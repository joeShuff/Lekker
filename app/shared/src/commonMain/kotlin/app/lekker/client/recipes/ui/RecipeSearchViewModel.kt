package app.lekker.client.recipes.ui

import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import app.lekker.client.recipes.domain.RecipeRepository
import app.lekker.client.ui.components.string
import app.lekker.client.ui.textField
import app.lekker.client.ui.watch
import app.lekker.recipes.RecipeSummary

/** Finds recipes by typing part of their name. */
class RecipeSearchViewModel(recipes: RecipeRepository, saved: SavedStateHandle) : ViewModel() {
    private val all = watch(recipes.all())
    val error: String? get() = all.error

    val search = saved.textField("search")

    /** The first few that match. Null until the recipes have loaded. */
    val matches: List<RecipeSummary>? by derivedStateOf {
        val words = search.string.lowercase().split(' ').filter { it.isNotEmpty() }
        all.value?.filter { r -> words.all { it in r.name.lowercase() } }?.take(6)
    }
}
