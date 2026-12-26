package app.lekker.client.recipes.ui

import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import app.lekker.client.domain.dayOf
import app.lekker.client.plan.domain.PlanRepository
import app.lekker.client.recipes.domain.RecipeRepository
import app.lekker.client.ui.components.string
import app.lekker.client.ui.textField
import app.lekker.client.ui.watch
import app.lekker.recipes.RecipeSummary
import kotlinx.datetime.LocalDate

/** Finds recipes by typing part of their name. */
class RecipeSearchViewModel(recipes: RecipeRepository, plan: PlanRepository, saved: SavedStateHandle) : ViewModel() {
    private val all = watch(recipes.all())
    val error: String? get() = all.error

    private val lastEaten = watch(plan.lastEaten())

    /** The day someone last ate [recipe]. */
    fun lastEaten(recipe: RecipeSummary): LocalDate? = lastEaten.value?.find { it.recipeId == recipe.id }?.let { dayOf(it.date) }

    val search = saved.textField("search")

    /** Those that match. Null until the recipes have loaded. */
    val matches: List<RecipeSummary>? by derivedStateOf {
        val words = search.string.lowercase().split(' ').filter { it.isNotEmpty() }
        all.value?.filter { r -> words.all { it in r.name.lowercase() } }
    }
}
