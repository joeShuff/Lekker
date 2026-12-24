package app.lekker.client.stock.data

import app.lekker.client.data.Cache
import app.lekker.client.data.Cached
import app.lekker.client.data.LekkerApi
import app.lekker.client.data.LiveUpdates
import app.lekker.client.stock.domain.StockRepository
import app.lekker.client.stock.domain.using
import app.lekker.stock.LocationDto
import app.lekker.stock.StockEventDto
import app.lekker.stock.StockInput
import app.lekker.stock.StockItemDto
import app.lekker.stock.StockPatch
import app.lekker.stock.UseRequest

private const val TOPIC = "stock"

/** The freezer and fridge part of the server's API. */
class StockRepositoryImpl(private val cache: Cache, private val api: LekkerApi, private val live: LiveUpdates) : StockRepository {
    override fun places(): Cached<List<LocationDto>> = cache.of("/api/storage", TOPIC)

    override fun items(): Cached<List<StockItemDto>> = cache.of("/api/stock", TOPIC)

    override fun history(): Cached<List<StockEventDto>> = cache.of("/api/stock/history", TOPIC)

    override fun use(item: StockItemDto, amount: Double) {
        val left = item.using(amount)
        items().change({ list -> list.mapNotNull { if (it.id == item.id) left else it } }) {
            api.post<Unit, UseRequest>("/api/stock/${item.id}/use", UseRequest(item.quantity - (left?.quantity ?: 0.0)))
        }
    }

    override suspend fun add(input: StockInput) {
        api.post<StockItemDto, StockInput>("/api/stock", input)
        live.changed(TOPIC)
    }

    override suspend fun edit(id: Long, patch: StockPatch) {
        api.patch<StockItemDto, StockPatch>("/api/stock/$id", patch)
        live.changed(TOPIC)
    }

    override suspend fun throwOut(id: Long) {
        api.delete("/api/stock/$id")
        live.changed(TOPIC)
    }
}
