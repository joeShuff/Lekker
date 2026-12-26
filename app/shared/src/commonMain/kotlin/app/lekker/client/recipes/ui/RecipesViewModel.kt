package app.lekker.client.recipes.ui

import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.saveable
import app.lekker.client.ingredients.domain.IngredientRepository
import app.lekker.client.plan.domain.PlanRepository
import app.lekker.client.recipes.domain.RecipeRepository
import app.lekker.client.recipes.domain.recipesWithIngredient
import app.lekker.client.ui.components.string
import app.lekker.client.ui.textField
import app.lekker.client.ui.watch
import app.lekker.recipes.RecipeSummary

/** Every recipe, to search and pick from. */
class RecipesViewModel(recipes: RecipeRepository, plan: PlanRepository, ingredients: IngredientRepository, saved: SavedStateHandle) : ViewModel() {
    private val fetched = watch(recipes.all())
    private val fetchedTags = watch(recipes.tags())
    private val history = watch(plan.lastEaten())
    private val uses = watch(recipes.uses())
    private val library = watch(ingredients.all())

    /** Null until they've loaded. */
    val all: List<RecipeSummary>? get() = fetched.value
    val error: String? get() = fetched.error
    val tags: List<String> get() = fetchedTags.value.orEmpty().map { it.tag }

    /** The day each recipe was last eaten, by its id. */
    val lastEaten: Map<Long, String> by derivedStateOf { history.value.orEmpty().associate { it.recipeId to it.date } }

    val search = saved.textField("search")
    private var chosenTag by saved.saveable { mutableStateOf<String?>(null) }

    /** The tag to show only the recipes of. The chosen one may have gone since. */
    val tag: String? get() = chosenTag?.takeIf { it in tags }

    /** Sorted by the longest since eaten, rather than by name. */
    var byEaten by saved.saveable { mutableStateOf(false) }

    /** The ingredients that match the search, for each recipe that uses any. */
    val ingredientsFound: Map<Long, List<String>> by derivedStateOf {
        recipesWithIngredient(search.string, uses.value.orEmpty(), library.value.orEmpty())
    }

    /** Those that match, in order. */
    val shown: List<RecipeSummary> by derivedStateOf {
        all.orEmpty().matching(search.string, tag, ingredientsFound.keys).let { if (byEaten) it.longestSinceEaten(lastEaten) else it }
    }

    /** Tapping the chosen tag again shows everything, as null does. */
    fun chooseTag(name: String?) {
        chosenTag = name.takeIf { it != tag }
    }
}

/**
 * Recipes with [text] in their name, description or tags, and [tag] if there is one. Those that only have it as an
 * ingredient come after them: they're [withIngredient].
 */
fun List<RecipeSummary>.matching(text: String, tag: String?, withIngredient: Set<Long> = emptySet()): List<RecipeSummary> {
    val term = text.trim()
    fun String.has() = contains(term, ignoreCase = true)
    val (about, others) = filter { tag == null || tag in it.tags }
        .partition { r -> r.name.has() || r.tags.any { it.has() } || r.description?.has() == true }
    return about + others.filter { it.id in withIngredient }
}

/** Longest since eaten first. Ones never eaten go at the end. */
fun List<RecipeSummary>.longestSinceEaten(lastEaten: Map<Long, String>) = sortedBy { lastEaten[it.id] ?: "9999" }
