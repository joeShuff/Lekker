package app.lekker.client.shopping.domain

import app.lekker.client.domain.Fetched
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

/** The shopping lists, what's on them, and the shops. */
interface ShoppingRepository {
    /** Emits when any of it may have changed. */
    val changes: Flow<Unit>

    fun allLists(): Fetched<List<ShoppingListSummary>>

    fun allShops(): Fetched<List<ShopDto>>

    /** Saves a new list, or the one with this [id]. */
    suspend fun saveList(id: Long?, input: ShoppingListInput)

    suspend fun deleteList(id: Long)

    /** Saves a new shop, or the one with this [id]. */
    suspend fun saveShop(id: Long?, input: ShopInput)

    suspend fun deleteShop(id: Long)

    /** Forgets the order things are bought in at a shop. */
    suspend fun forgetOrder(shopId: Long)

    fun suggestions(): Fetched<List<Suggestion>>

    /** A list's items, kept once whichever shop they were last sorted for, so changing shop works offline too. */
    fun list(id: Long): Fetched<ShoppingListDetail>

    /** The shop we're walking round with a list, or null for none. */
    fun shopFor(listId: Long): ShopDto?

    fun chooseShop(listId: Long, shopId: Long?)

    /** The id an item has now, as it may have been added while [id] was still temporary. */
    fun realId(id: Long): Long

    /** Adds an item. The server may put it together with one that's already there. [row] is how it'll probably look. */
    fun add(input: ShoppingItemInput, row: ShoppingItemDto)

    /** Adds several, and waits for them to be saved or kept for later. */
    suspend fun addAll(listId: Long, inputs: List<ShoppingItemInput>, rows: List<ShoppingItemDto>)

    /** Everything that has happened to an item, newest first. */
    fun history(itemId: Long): Fetched<List<ItemEventDto>>

    fun check(item: ShoppingItemDto, shopId: Long?)

    fun uncheck(item: ShoppingItemDto)

    fun delete(item: ShoppingItemDto)

    fun setCheckIfNeeded(item: ShoppingItemDto, check: Boolean)

    /** Changes an item's details. Throws when it can't, so the form can stay open and say why. */
    suspend fun edit(item: ShoppingItemDto, patch: ShoppingItemPatch, aisle: String?)

    fun clearBought(listId: Long)
}
