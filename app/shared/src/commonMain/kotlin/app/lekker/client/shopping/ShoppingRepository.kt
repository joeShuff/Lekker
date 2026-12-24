package app.lekker.client.shopping

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.lekker.client.data.Cache
import app.lekker.client.data.Cached
import app.lekker.client.data.LekkerApi
import app.lekker.client.data.LiveUpdates
import app.lekker.client.data.Preferences
import app.lekker.client.offline.AddItems
import app.lekker.client.offline.CheckItem
import app.lekker.client.offline.ClearBought
import app.lekker.client.offline.DeleteItem
import app.lekker.client.offline.EditItem
import app.lekker.client.offline.Outbox
import app.lekker.client.offline.UncheckItem
import app.lekker.client.offline.temporaryId
import app.lekker.shopping.ShopDto
import app.lekker.shopping.ShopInput
import app.lekker.shopping.ShoppingItemDto
import app.lekker.shopping.ShoppingItemInput
import app.lekker.shopping.ShoppingItemPatch
import app.lekker.shopping.ShoppingListDetail
import app.lekker.shopping.ShoppingListInput
import app.lekker.shopping.ShoppingListSummary
import app.lekker.shopping.Suggestion
import kotlin.time.Clock
import kotlinx.coroutines.flow.Flow

private const val TOPIC = "shopping"
private const val NO_SHOP = 0L

private fun shopKey(listId: Long) = "shopping.shop.$listId"

/** The shopping part of the server's API. */
class ShoppingRepository(
    private val cache: Cache,
    private val api: LekkerApi,
    private val live: LiveUpdates,
    private val outbox: Outbox,
    private val preferences: Preferences,
) {
    /** Emits when any of it may have changed. */
    val changes: Flow<Unit> = live.changes(TOPIC)

    fun allLists(): Cached<List<ShoppingListSummary>> = cache.of("/api/shopping-lists", TOPIC)

    fun allShops(): Cached<List<ShopDto>> = cache.of("/api/shops", TOPIC)

    /** Saves a new list, or the one with this [id]. */
    suspend fun saveList(id: Long?, input: ShoppingListInput) {
        if (id == null) {
            api.post<Unit, ShoppingListInput>("/api/shopping-lists", input)
        } else {
            api.patch<Unit, ShoppingListInput>("/api/shopping-lists/$id", input)
        }
        live.changed(TOPIC)
    }

    suspend fun deleteList(id: Long) {
        api.delete("/api/shopping-lists/$id")
        live.changed(TOPIC)
    }

    /** Saves a new shop, or the one with this [id]. */
    suspend fun saveShop(id: Long?, input: ShopInput) {
        if (id == null) api.post<Unit, ShopInput>("/api/shops", input) else api.patch<Unit, ShopInput>("/api/shops/$id", input)
        live.changed(TOPIC)
    }

    suspend fun deleteShop(id: Long) {
        api.delete("/api/shops/$id")
        live.changed(TOPIC)
    }

    /** Forgets the order things are bought in at a shop. */
    suspend fun forgetOrder(shopId: Long) {
        api.post<Unit, Map<String, String>>("/api/shops/$shopId/forget-order", emptyMap())
        live.changed(TOPIC)
    }

    fun suggestions(): Cached<List<Suggestion>> = cache.of("/api/shopping-suggestions", TOPIC)

    /** A list's items, kept once whichever shop they were last sorted for, so changing shop works offline too. */
    fun list(id: Long): Cached<ShoppingListDetail> {
        val path = "/api/shopping-lists/$id"
        return cache.entry(path, TOPIC, ShoppingListDetail.serializer()) {
            val at = shopFor(id)?.id
            api.get(path + if (at != null) "?shopId=$at" else "")
        }
    }

    /** Shops picked on this phone, by list id. Missing means the list's usual shop. */
    private var chosenShops by mutableStateOf(emptyMap<Long, Long>())

    /** The shop we're walking round with a list, or null for none. */
    fun shopFor(listId: Long): ShopDto? {
        val id = chosenShops[listId] ?: preferences[shopKey(listId)] ?: allLists().value?.find { it.id == listId }?.shopId
        return allShops().value?.find { it.id == id }
    }

    fun chooseShop(listId: Long, shopId: Long?) {
        chosenShops = chosenShops + (listId to (shopId ?: NO_SHOP))
        preferences[shopKey(listId)] = shopId ?: NO_SHOP
    }

    // Changes to what's on a list go through the outbox, so they work offline

    /** The id an item has now, as it may have been added while [id] was still temporary. */
    fun realId(id: Long): Long = outbox.realId(id)

    /** Adds an item. The server may put it together with one that's already there. [row] is how it'll probably look. */
    fun add(input: ShoppingItemInput, row: ShoppingItemDto) = outbox.send(AddItems(row.listId, listOf(input), listOf(row)))

    /** Adds several, and waits for them to be saved or kept for later. */
    suspend fun addAll(listId: Long, inputs: List<ShoppingItemInput>, rows: List<ShoppingItemDto>) {
        outbox.save(AddItems(listId, inputs, rows))
    }

    fun check(item: ShoppingItemDto, shopId: Long?) = outbox.send(CheckItem(item, shopId))

    fun uncheck(item: ShoppingItemDto) = outbox.send(UncheckItem(item))

    fun delete(item: ShoppingItemDto) = outbox.send(DeleteItem(item))

    fun setCheckIfNeeded(item: ShoppingItemDto, check: Boolean) = outbox.send(EditItem(item, ShoppingItemPatch(checkIfNeeded = check)))

    /** Changes an item's details. Throws when it can't, so the form can stay open and say why. */
    suspend fun edit(item: ShoppingItemDto, patch: ShoppingItemPatch, aisle: String?) {
        if (patch != ShoppingItemPatch()) outbox.save(EditItem(item, patch, aisle))
    }

    fun clearBought(listId: Long) = outbox.send(ClearBought(listId))
}

/** How an item will probably look on the list, until the server says. */
internal fun ShoppingItemInput.toItem(listId: Long, name: String) = ShoppingItemDto(
    id = temporaryId(),
    listId = listId,
    name = name,
    ingredientId = ingredientId,
    amount = amount,
    unit = unit,
    note = note,
    priority = priority ?: "normal",
    tags = tags.orEmpty(),
    categoryId = categoryId,
    recipeId = recipeId,
    createdAt = Clock.System.now().toString(),
)
