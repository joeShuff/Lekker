package app.lekker.client.ingredients.data

import app.lekker.client.data.Cache
import app.lekker.client.data.Cached
import app.lekker.client.data.LekkerApi
import app.lekker.client.data.LiveUpdates
import app.lekker.client.ingredients.domain.AisleRepository
import app.lekker.ingredients.CategoryDto
import app.lekker.ingredients.CategoryInput
import app.lekker.ingredients.CategoryOrder

private const val TOPIC = "categories"

/** The aisles part of the server's API, which calls them categories. */
class AisleRepositoryImpl(private val cache: Cache, private val api: LekkerApi, private val live: LiveUpdates) : AisleRepository {
    override fun all(): Cached<List<CategoryDto>> = cache.of("/api/categories", TOPIC)

    override suspend fun save(id: Long?, name: String) {
        val input = CategoryInput(name)
        if (id == null) api.post<Unit, CategoryInput>("/api/categories", input) else api.patch<Unit, CategoryInput>("/api/categories/$id", input)
        live.changed(TOPIC)
    }

    override fun reorder(ids: List<Long>): Unit = all().change({ aisles -> aisles.sortedBy { ids.indexOf(it.id) } }) {
        api.put<Unit, CategoryOrder>("/api/categories/order", CategoryOrder(ids))
    }

    override suspend fun remove(id: Long) {
        api.delete("/api/categories/$id")
        live.changed(TOPIC)
    }
}
