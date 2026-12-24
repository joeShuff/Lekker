package app.lekker.client.shopping.domain

import app.lekker.client.domain.Fetched
import app.lekker.ingredients.CategoryDto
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

    /** The same lists, for the pages that can add to them. */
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

    suspend fun lists(): List<ShoppingListSummary>

    suspend fun shops(): List<ShopDto>

    suspend fun suggestions(): List<Suggestion>

    suspend fun aisles(): List<CategoryDto>

    /** A list's items, in the order you walk round a shop if there is one. */
    suspend fun list(id: Long, shopId: Long?): ShoppingListDetail

    /** The server may put it together with an item that's already there. */
    suspend fun add(listId: Long, input: ShoppingItemInput): ShoppingItemDto

    suspend fun addAll(listId: Long, inputs: List<ShoppingItemInput>)

    suspend fun edit(itemId: Long, patch: ShoppingItemPatch): ShoppingItemDto

    suspend fun check(itemId: Long, shopId: Long?): ShoppingItemDto

    suspend fun uncheck(itemId: Long): ShoppingItemDto

    suspend fun delete(itemId: Long)

    suspend fun clearBought(listId: Long): Unit
}
