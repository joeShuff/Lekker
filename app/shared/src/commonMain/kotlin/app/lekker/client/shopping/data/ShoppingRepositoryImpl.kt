package app.lekker.client.shopping.data

import app.lekker.client.data.ApiException
import app.lekker.client.data.LekkerApi
import app.lekker.client.data.LiveUpdates
import app.lekker.client.shopping.domain.ShoppingRepository
import app.lekker.ingredients.CategoryDto
import app.lekker.shopping.CheckRequest
import app.lekker.shopping.ShopDto
import app.lekker.shopping.ShoppingItemDto
import app.lekker.shopping.ShoppingItemInput
import app.lekker.shopping.ShoppingItemPatch
import app.lekker.shopping.ShoppingListDetail
import app.lekker.shopping.ShoppingListSummary
import app.lekker.shopping.Suggestion
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.flow.Flow

/** The shopping part of the server's API. */
class ShoppingRepositoryImpl(private val api: LekkerApi, live: LiveUpdates) : ShoppingRepository {
    override val changes: Flow<Unit> = live.changes("shopping")

    override suspend fun lists(): List<ShoppingListSummary> = api.get("/api/shopping-lists")

    override suspend fun shops(): List<ShopDto> = api.get("/api/shops")

    override suspend fun suggestions(): List<Suggestion> = api.get("/api/shopping-suggestions")

    override suspend fun aisles(): List<CategoryDto> = api.get("/api/categories")

    override suspend fun list(id: Long, shopId: Long?): ShoppingListDetail =
        api.get("/api/shopping-lists/$id" + if (shopId != null) "?shopId=$shopId" else "")

    override suspend fun add(listId: Long, input: ShoppingItemInput): ShoppingItemDto = api.post("/api/shopping-lists/$listId/items", input)

    override suspend fun edit(itemId: Long, patch: ShoppingItemPatch): ShoppingItemDto = api.patch("/api/shopping-items/$itemId", patch)

    override suspend fun check(itemId: Long, shopId: Long?): ShoppingItemDto = api.post("/api/shopping-items/$itemId/check", CheckRequest(shopId))

    override suspend fun uncheck(itemId: Long): ShoppingItemDto = api.post("/api/shopping-items/$itemId/uncheck", emptyMap<String, String>())

    override suspend fun delete(itemId: Long) {
        try {
            api.delete("/api/shopping-items/$itemId")
        } catch (e: ApiException) {
            // Someone else removed it first, which is just as good.
            if (e.status != HttpStatusCode.NotFound) throw e
        }
    }

    override suspend fun clearBought(listId: Long): Unit = api.post("/api/shopping-lists/$listId/clear-checked", emptyMap<String, String>())
}
