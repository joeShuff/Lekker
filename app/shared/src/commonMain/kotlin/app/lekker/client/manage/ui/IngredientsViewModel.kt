package app.lekker.client.manage.ui

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.setValue
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.saveable
import app.lekker.client.domain.Session
import app.lekker.client.domain.features
import app.lekker.client.ingredients.domain.AisleRepository
import app.lekker.client.ingredients.domain.IngredientRepository
import app.lekker.client.ui.action
import app.lekker.client.ui.components.string
import app.lekker.client.ui.textField
import app.lekker.client.ui.watch
import app.lekker.ingredients.CategoryDto
import app.lekker.ingredients.IngredientDto
import app.lekker.ingredients.IngredientInput

/** Which ingredients to show. */
sealed interface IngredientFilter {
    data object All : IngredientFilter

    data object BulkStored : IngredientFilter

    data object NoAisle : IngredientFilter

    data class InAisle(val id: Long) : IngredientFilter
}

private val filterSaver = Saver<IngredientFilter, Long>(
    save = {
        when (it) {
            IngredientFilter.All -> 0
            IngredientFilter.BulkStored -> -1
            IngredientFilter.NoAisle -> -2
            is IngredientFilter.InAisle -> it.id
        }
    },
    restore = {
        when (it) {
            0L -> IngredientFilter.All
            -1L -> IngredientFilter.BulkStored
            -2L -> IngredientFilter.NoAisle
            else -> IngredientFilter.InAisle(it)
        }
    },
)

class IngredientsViewModel(ingredients: IngredientRepository, aisles: AisleRepository, private val session: Session, saved: SavedStateHandle) : ViewModel() {
    private val fetched = watch(ingredients.all())
    private val fetchedAisles = watch(aisles.all())
    val loading: Boolean get() = fetched.value == null
    val error: String? get() = fetched.error

    val search = saved.textField("search")
    var filter by saved.saveable(stateSaver = filterSaver) { mutableStateOf<IngredientFilter>(IngredientFilter.All) }
    val filters: List<Pair<IngredientFilter, String>>
        get() {
            val always = listOf(IngredientFilter.All to "All", IngredientFilter.BulkStored to "Bulk stored")
            // Aisles are only for shopping.
            if (!session.features.shopping) return always
            return always + fetchedAisles.value.orEmpty().map { IngredientFilter.InAisle(it.id) to it.name } + (IngredientFilter.NoAisle to "No aisle")
        }

    val shown: List<IngredientDto>
        get() {
            val typed = search.string.trim()
            return fetched.value.orEmpty().filter { it.isCalled(typed) && it.passes(filter) }
        }

    private fun IngredientDto.isCalled(typed: String) =
        name.contains(typed, ignoreCase = true) || pluralName?.contains(typed, ignoreCase = true) == true

    private fun IngredientDto.passes(filter: IngredientFilter) = when (filter) {
        IngredientFilter.All -> true
        IngredientFilter.BulkStored -> bulkStored
        IngredientFilter.NoAisle -> categoryId == null
        is IngredientFilter.InAisle -> categoryId == filter.id
    }

    var editing by mutableStateOf<IngredientDto?>(null)
    var adding by mutableStateOf(false)
}

/** Adds an ingredient, or changes this one. */
class IngredientViewModel(
    val ingredient: IngredientDto?,
    private val ingredients: IngredientRepository,
    aisles: AisleRepository,
) : ViewModel() {
    private val fetchedAisles = watch(aisles.all())
    val aisles: List<CategoryDto> get() = fetchedAisles.value.orEmpty()

    val name = TextFieldState(ingredient?.name.orEmpty())
    val plural = TextFieldState(ingredient?.pluralName.orEmpty())
    val notes = TextFieldState(ingredient?.notes.orEmpty())
    private var aisleId by mutableStateOf(ingredient?.categoryId)
    val aisle: CategoryDto? get() = aisles.find { it.id == aisleId }
    var unit by mutableStateOf(ingredient?.defaultUnit)
    var bulkStored by mutableStateOf(ingredient?.bulkStored == true)

    fun chooseAisle(aisle: CategoryDto?) {
        aisleId = aisle?.id
    }

    val saving = action()
    val ready: Boolean get() = name.text.isNotBlank()

    fun save() = saving.run {
        ingredients.save(
            ingredient?.id,
            IngredientInput(
                name.string.trim(),
                plural.string.trim().ifEmpty { null },
                aisleId,
                unit,
                notes.string.ifBlank { null },
                bulkStored,
            ),
        )
    }

    // Merging it into another, for the same thing under two names

    private val fetchedIngredients = watch(ingredients.all())
    private val others get() = fetchedIngredients.value.orEmpty().filter { it.id != ingredient?.id }
    val otherNames: List<String> get() = others.map { it.name }
    val mergeName = TextFieldState()

    /** The one whose name is typed in full. */
    val mergeInto: IngredientDto? get() = others.find { it.name.equals(mergeName.string.trim(), ignoreCase = true) }
    var askingToMerge by mutableStateOf(false)

    fun merge() {
        val into = mergeInto ?: return
        if (ingredient != null) saving.run { ingredients.merge(ingredient.id, into.id) }
    }

    var askingToDelete by mutableStateOf(false)

    fun delete() {
        if (ingredient != null) saving.run { ingredients.remove(ingredient.id) }
    }
}
