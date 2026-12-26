package app.lekker.client.recipes.ui

import androidx.compose.foundation.text.input.clearText
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.setValue
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.saveable
import app.lekker.client.ingredients.domain.IngredientRepository
import app.lekker.client.recipes.domain.Have
import app.lekker.client.recipes.domain.HaveOption
import app.lekker.client.recipes.domain.Match
import app.lekker.client.recipes.domain.RecipeRepository
import app.lekker.client.recipes.domain.haveOf
import app.lekker.client.recipes.domain.haveOptions
import app.lekker.client.recipes.domain.matchRecipes
import app.lekker.client.recipes.domain.usedIn
import app.lekker.client.stock.domain.StockRepository
import app.lekker.client.ui.components.string
import app.lekker.client.ui.textField
import app.lekker.client.ui.watch
import app.lekker.ingredients.IngredientDto

private val havesSaver = listSaver<List<Have>, String>({ haves -> haves.map { it.toText() } }, { it.map(::haveOf) })

/** Finds the recipes that use the most of what's at home, to begin with [start]. */
class FindRecipesViewModel(
    start: List<Have>,
    recipes: RecipeRepository,
    ingredients: IngredientRepository,
    stock: StockRepository,
    saved: SavedStateHandle,
) : ViewModel() {
    private val fetchedRecipes = watch(recipes.all())
    private val fetchedUses = watch(recipes.uses())
    private val library = watch(ingredients.all())
    private val inStock = watch(stock.items())

    val error: String? get() = fetchedRecipes.error ?: fetchedUses.error ?: library.error
    val loading: Boolean get() = fetchedRecipes.value == null || fetchedUses.value == null || library.value == null

    var haves by saved.saveable(stateSaver = havesSaver) { mutableStateOf(start) }
        private set
    val search = saved.textField("search")
    val typing: Boolean get() = search.string.isNotBlank()

    private val usable: List<IngredientDto> by derivedStateOf { library.value.orEmpty().usedIn(fetchedUses.value.orEmpty()) }

    /** What the typed text could mean. */
    val options: List<HaveOption> by derivedStateOf { haveOptions(search.string, usable, haves) }

    /** What's in the freezer, fridge and cupboard that a recipe uses. */
    val stored: List<IngredientDto> by derivedStateOf {
        val ids = inStock.value.orEmpty().map { it.ingredientId }.toSet()
        usable.filter { it.id in ids && Have.One(it.id) !in haves }
    }

    private val matches: List<Match> by derivedStateOf {
        matchRecipes(haves, fetchedRecipes.value.orEmpty(), fetchedUses.value.orEmpty(), library.value.orEmpty())
    }

    /** The recipes found, by how many of the haves they use. */
    val found: List<Pair<Int, List<Match>>> by derivedStateOf { matches.groupBy { it.uses }.toList() }

    /** Whether some ingredients are left out of what a recipe needs, because they're always at home. */
    val leavesOutBulk: Boolean get() = library.value.orEmpty().any { it.bulkStored }

    fun name(have: Have): String = when (have) {
        is Have.One -> library.value?.find { it.id == have.ingredientId }?.name ?: "…"
        is Have.Any -> "Any ${have.word}"
    }

    fun add(have: Have) {
        if (have !in haves) haves = haves + have
        search.clearText()
    }

    /** Adds the likeliest of [options]. */
    fun addFirst() {
        options.firstOrNull()?.let { add(it.have) }
    }

    fun remove(have: Have) {
        haves = haves - have
    }

    fun clear() {
        haves = emptyList()
    }
}
