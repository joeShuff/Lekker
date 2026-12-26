package app.lekker.client.shopping.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import app.lekker.client.ingredients.domain.IngredientRepository
import app.lekker.client.shopping.domain.AddToList
import app.lekker.client.shopping.domain.ListLine
import app.lekker.client.shopping.domain.ShoppingRepository
import app.lekker.client.ui.action
import app.lekker.client.ui.watch
import app.lekker.shopping.ShoppingListSummary

/** Which ingredients to put on which shopping list. */
class AddToListViewModel(shopping: ShoppingRepository, ingredients: IngredientRepository, private val addToList: AddToList) : ViewModel() {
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

    /** Only what was tapped: the rest follow their lines, which change when something is made instead of bought. */
    private var tapped by mutableStateOf(emptyMap<String, Boolean>())

    fun isTicked(line: ListLine) = !line.making && tapped[line.key] ?: (line.skipReason == null)

    fun toggle(line: ListLine) {
        tapped = tapped + (line.key to !isTicked(line))
    }

    val adding = action()

    /** How many were added, once they have been. */
    var added by mutableStateOf<Int?>(null)
        private set

    fun add(lines: List<ListLine>) = adding.run {
        val list = target ?: return@run
        addToList(list, lines, library.value.orEmpty())
        added = lines.size
    }
}
