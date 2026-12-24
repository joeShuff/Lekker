package app.lekker.client.shopping

import app.lekker.client.data.ApiException
import app.lekker.client.data.Cache
import app.lekker.client.data.Cached
import app.lekker.client.data.LekkerApi
import app.lekker.client.data.LiveUpdates
import app.lekker.ingredients.CategoryDto
import app.lekker.shopping.AddedItems
import app.lekker.shopping.BulkItems
import app.lekker.shopping.CheckRequest
import app.lekker.shopping.ShopDto
import app.lekker.shopping.ShopInput
import app.lekker.shopping.ShoppingItemDto
import app.lekker.shopping.ShoppingItemInput
import app.lekker.shopping.ShoppingItemPatch
import app.lekker.shopping.ShoppingListDetail
import app.lekker.shopping.ShoppingListInput
import app.lekker.shopping.ShoppingListSummary
import app.lekker.shopping.Suggestion
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.flow.Flow

/** The shopping part of the server's API. */
class ShoppingRepository(private val cache: Cache, private val api: LekkerApi, private val live: LiveUpdates) {
    /** Emits when any of it may have changed. */
    val changes: Flow<Unit> = live.changes("shopping")

    /** The same lists, for the pages that can add to them. */
    fun allLists(): Cached<List<ShoppingListSummary>> = cache.of("/api/shopping-lists", "shopping")

    fun allShops(): Cached<List<ShopDto>> = cache.of("/api/shops", "shopping")

    /** Saves a new list, or the one with this [id]. */
    suspend fun saveList(id: Long?, input: ShoppingListInput) {
        if (id == null) {
            api.post<Unit, ShoppingListInput>("/api/shopping-lists", input)
        } else {
            api.patch<Unit, ShoppingListInput>("/api/shopping-lists/$id", input)
        }
        live.changed("shopping")
    }

    suspend fun deleteList(id: Long) {
        api.delete("/api/shopping-lists/$id")
        live.changed("shopping")
    }

    /** Saves a new shop, or the one with this [id]. */
    suspend fun saveShop(id: Long?, input: ShopInput) {
        if (id == null) api.post<Unit, ShopInput>("/api/shops", input) else api.patch<Unit, ShopInput>("/api/shops/$id", input)
        live.changed("shopping")
    }

    suspend fun deleteShop(id: Long) {
        api.delete("/api/shops/$id")
        live.changed("shopping")
    }

    /** Forgets the order things are bought in at a shop. */
    suspend fun forgetOrder(shopId: Long) {
        api.post<Unit, Map<String, String>>("/api/shops/$shopId/forget-order", emptyMap())
        live.changed("shopping")
    }

    suspend fun lists(): List<ShoppingListSummary> = api.get("/api/shopping-lists")

    suspend fun shops(): List<ShopDto> = api.get("/api/shops")

    suspend fun suggestions(): List<Suggestion> = api.get("/api/shopping-suggestions")

    suspend fun aisles(): List<CategoryDto> = api.get("/api/categories")

    /** A list's items, in the order you walk round a shop if there is one. */
    suspend fun list(id: Long, shopId: Long?): ShoppingListDetail =
        api.get("/api/shopping-lists/$id" + if (shopId != null) "?shopId=$shopId" else "")

    /** The server may put it together with an item that's already there. */
    suspend fun add(listId: Long, input: ShoppingItemInput): ShoppingItemDto = api.post("/api/shopping-lists/$listId/items", input)

    suspend fun addAll(listId: Long, inputs: List<ShoppingItemInput>) {
        api.post<AddedItems, BulkItems>("/api/shopping-lists/$listId/items/bulk", BulkItems(inputs))
        live.changed("shopping")
    }

    suspend fun edit(itemId: Long, patch: ShoppingItemPatch): ShoppingItemDto = api.patch("/api/shopping-items/$itemId", patch)

    suspend fun check(itemId: Long, shopId: Long?): ShoppingItemDto = api.post("/api/shopping-items/$itemId/check", CheckRequest(shopId))

    suspend fun uncheck(itemId: Long): ShoppingItemDto = api.post("/api/shopping-items/$itemId/uncheck", emptyMap<String, String>())

    suspend fun delete(itemId: Long) {
        try {
            api.delete("/api/shopping-items/$itemId")
        } catch (e: ApiException) {
            // Someone else removed it first, which is just as good.
            if (e.status != HttpStatusCode.NotFound) throw e
        }
    }

    suspend fun clearBought(listId: Long): Unit = api.post("/api/shopping-lists/$listId/clear-checked", emptyMap<String, String>())
}
