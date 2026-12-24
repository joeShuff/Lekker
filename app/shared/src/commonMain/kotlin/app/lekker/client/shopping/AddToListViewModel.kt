package app.lekker.client.shopping

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import app.lekker.client.data.watch
import app.lekker.client.ingredients.IngredientRepository
import app.lekker.client.ui.action
import app.lekker.shopping.ShoppingItemInput
import app.lekker.shopping.ShoppingListSummary

/** An ingredient that could go on a list. */
class ListLine(
    val key: String,
    val label: String,
    val detail: String? = null,
    /** Why it starts unticked, like having some already. */
    val skipReason: String? = null,
    val input: ShoppingItemInput,
)

/** Which ingredients to put on which shopping list. */
class AddToListViewModel(private val shopping: ShoppingRepository, ingredients: IngredientRepository) : ViewModel() {
    private val fetchedLists = watch(shopping.allLists())
    private val library = watch(ingredients.all())

    val lists: List<ShoppingListSummary> get() = fetchedLists.value.orEmpty()
    private var listId by mutableStateOf<Long?>(null)

    /** The list to add to. */
    val target: ShoppingListSummary? get() = lists.find { it.id == listId } ?: lists.firstOrNull()

    fun chooseList(list: ShoppingListSummary) {
        listId = list.id
    }

    fun isBulkStored(line: ListLine) = library.value.orEmpty().any { it.id == line.input.ingredientId && it.bulkStored }

    /** Only what was tapped, so the rest can still change while it loads. */
    private var flipped by mutableStateOf(emptySet<String>())

    fun isTicked(line: ListLine) = (line.skipReason == null) != (line.key in flipped)

    fun toggle(line: ListLine) {
        flipped = if (line.key in flipped) flipped - line.key else flipped + line.key
    }

    val adding = action()

    /** How many were added, once they have been. */
    var added by mutableStateOf<Int?>(null)
        private set

    fun add(lines: List<ListLine>) = adding.run {
        val list = target ?: return@run
        val rows = lines.map { line ->
            val ingredient = library.value?.find { it.id == line.input.ingredientId }
            line.input.toItem(list.id, line.label).copy(
                categoryId = ingredient?.categoryId,
                categoryName = ingredient?.categoryName,
                checkIfNeeded = ingredient?.bulkStored == true && line.input.recipeId != null,
            )
        }
        shopping.addAll(list.id, lines.map { it.input }, rows)
        added = lines.size
    }
}
