package app.lekker.client.manage.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import app.lekker.client.shopping.domain.ShoppingRepository
import app.lekker.client.ui.watch
import app.lekker.shopping.ShopDto
import app.lekker.shopping.ShopInput
import app.lekker.shopping.ShoppingListInput
import app.lekker.shopping.ShoppingListSummary

/** The sheets of the lists and shops page. A null list or shop is a new one. */
sealed interface ListsAndShopsSheet {
    class OfList(val list: ShoppingListSummary?) : ListsAndShopsSheet

    class OfShop(val shop: ShopDto?) : ListsAndShopsSheet
}

class ListsAndShopsViewModel(repository: ShoppingRepository) : ViewModel() {
    private val fetchedLists = watch(repository.allLists())
    private val fetchedShops = watch(repository.allShops())
    val lists: List<ShoppingListSummary> get() = fetchedLists.value.orEmpty()
    val shops: List<ShopDto> get() = fetchedShops.value.orEmpty()
    val error: String? get() = fetchedLists.error ?: fetchedShops.error

    var sheet by mutableStateOf<ListsAndShopsSheet?>(null)

    fun usualShop(list: ShoppingListSummary): String? = shops.find { it.id == list.shopId }?.name
}

/** Adds a shopping list, or changes this one. */
class ListViewModel(private val list: ShoppingListSummary?, private val repository: ShoppingRepository) : NamingViewModel(list?.name) {
    private val fetchedLists = watch(repository.allLists())
    private val fetchedShops = watch(repository.allShops())
    val shops: List<ShopDto> get() = fetchedShops.value.orEmpty()

    private var shopId by mutableStateOf(list?.shopId)
    val shop: ShopDto? get() = shops.find { it.id == shopId }

    fun chooseShop(shop: ShopDto?) {
        shopId = shop?.id
    }

    override suspend fun send(name: String) = repository.saveList(list?.id, ShoppingListInput(name, shopId))

    /** There's always one list left. */
    override val deleteQuestion: String?
        get() = list?.takeIf { fetchedLists.value.orEmpty().size > 1 }?.let { "Delete the ${it.name} list and everything on it?" }

    override suspend fun sendDelete() {
        list?.let { repository.deleteList(it.id) }
    }
}

/** Adds a shop, or changes this one. */
class ShopViewModel(private val shop: ShopDto?, private val repository: ShoppingRepository) : NamingViewModel(shop?.name) {
    val trips = shop?.trips ?: 0

    override suspend fun send(name: String) = repository.saveShop(shop?.id, ShopInput(name))

    override val deleteQuestion = shop?.let { "Delete ${it.name}?" }

    override suspend fun sendDelete() {
        shop?.let { repository.deleteShop(it.id) }
    }

    /** Whether we're asking if they're sure. */
    var askingToForget by mutableStateOf(false)

    fun forgetOrder() = saving.run {
        shop?.let { repository.forgetOrder(it.id) }
    }
}
