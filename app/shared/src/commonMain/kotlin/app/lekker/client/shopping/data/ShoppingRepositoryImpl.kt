package app.lekker.client.shopping.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.lekker.client.data.Cache
import app.lekker.client.data.Cached
import app.lekker.client.data.LekkerApi
import app.lekker.client.data.LiveUpdates
import app.lekker.client.domain.Preferences
import app.lekker.client.offline.data.AddItems
import app.lekker.client.offline.data.CheckItem
import app.lekker.client.offline.data.ClearBought
import app.lekker.client.offline.data.DeleteItem
import app.lekker.client.offline.data.EditItem
import app.lekker.client.offline.data.Outbox
import app.lekker.client.offline.data.UncheckItem
import app.lekker.client.shopping.domain.ShoppingRepository
import app.lekker.shopping.ItemEventDto
import app.lekker.shopping.ShopDto
import app.lekker.shopping.ShopInput
import app.lekker.shopping.ShoppingItemDto
import app.lekker.shopping.ShoppingItemInput
import app.lekker.shopping.ShoppingItemPatch
import app.lekker.shopping.ShoppingListDetail
import app.lekker.shopping.ShoppingListInput
import app.lekker.shopping.ShoppingListSummary
import app.lekker.shopping.Suggestion
import kotlinx.coroutines.flow.Flow

private const val TOPIC = "shopping"
private const val NO_SHOP = 0L

private fun shopKey(listId: Long) = "shopping.shop.$listId"

/** The shopping part of the server's API. */
class ShoppingRepositoryImpl(
    private val cache: Cache,
    private val api: LekkerApi,
    private val live: LiveUpdates,
    private val outbox: Outbox,
    private val preferences: Preferences,
) : ShoppingRepository {
    override val changes: Flow<Unit> = live.changes(TOPIC)

    override fun allLists(): Cached<List<ShoppingListSummary>> = cache.of("/api/shopping-lists", TOPIC)

    override fun allShops(): Cached<List<ShopDto>> = cache.of("/api/shops", TOPIC)

    override suspend fun saveList(id: Long?, input: ShoppingListInput) {
        if (id == null) {
            api.post<Unit, ShoppingListInput>("/api/shopping-lists", input)
        } else {
            api.patch<Unit, ShoppingListInput>("/api/shopping-lists/$id", input)
        }
        live.changed(TOPIC)
    }

    override suspend fun deleteList(id: Long) {
        api.delete("/api/shopping-lists/$id")
        live.changed(TOPIC)
    }

    override suspend fun saveShop(id: Long?, input: ShopInput) {
        if (id == null) api.post<Unit, ShopInput>("/api/shops", input) else api.patch<Unit, ShopInput>("/api/shops/$id", input)
        live.changed(TOPIC)
    }

    override suspend fun deleteShop(id: Long) {
        api.delete("/api/shops/$id")
        live.changed(TOPIC)
    }

    override suspend fun forgetOrder(shopId: Long) {
        api.post<Unit, Map<String, String>>("/api/shops/$shopId/forget-order", emptyMap())
        live.changed(TOPIC)
    }

    override fun suggestions(): Cached<List<Suggestion>> = cache.of("/api/shopping-suggestions", TOPIC)

    override fun list(id: Long): Cached<ShoppingListDetail> {
        val path = "/api/shopping-lists/$id"
        return cache.entry(path, TOPIC, serializer = ShoppingListDetail.serializer()) {
            val at = shopFor(id)?.id
            api.get(path + if (at != null) "?shopId=$at" else "")
        }
    }

    /** Shops picked on this phone, by list id. Missing means the list's usual shop. */
    private var chosenShops by mutableStateOf(emptyMap<Long, Long>())

    override fun shopFor(listId: Long): ShopDto? {
        val id = chosenShops[listId] ?: preferences[shopKey(listId)] ?: allLists().value?.find { it.id == listId }?.shopId
        return allShops().value?.find { it.id == id }
    }

    override fun chooseShop(listId: Long, shopId: Long?) {
        chosenShops = chosenShops + (listId to (shopId ?: NO_SHOP))
        preferences[shopKey(listId)] = shopId ?: NO_SHOP
    }

    override fun history(itemId: Long): Cached<List<ItemEventDto>> = cache.of("/api/shopping-items/${realId(itemId)}/history", TOPIC)

    // Changes to what's on a list go through the outbox, so they work offline

    override fun realId(id: Long): Long = outbox.realId(id)

    override fun add(input: ShoppingItemInput, row: ShoppingItemDto): Unit = outbox.send(AddItems(row.listId, listOf(input), listOf(row)))

    override suspend fun addAll(listId: Long, inputs: List<ShoppingItemInput>, rows: List<ShoppingItemDto>) {
        outbox.save(AddItems(listId, inputs, rows))
    }

    override fun check(item: ShoppingItemDto, shopId: Long?): Unit = outbox.send(CheckItem(item, shopId))

    override fun uncheck(item: ShoppingItemDto): Unit = outbox.send(UncheckItem(item))

    override fun delete(item: ShoppingItemDto): Unit = outbox.send(DeleteItem(item))

    override fun setCheckIfNeeded(item: ShoppingItemDto, check: Boolean): Unit = outbox.send(EditItem(item, ShoppingItemPatch(checkIfNeeded = check)))

    override suspend fun edit(item: ShoppingItemDto, patch: ShoppingItemPatch, aisle: String?) {
        if (patch != ShoppingItemPatch()) outbox.save(EditItem(item, patch, aisle))
    }

    override fun clearBought(listId: Long): Unit = outbox.send(ClearBought(listId))
}
