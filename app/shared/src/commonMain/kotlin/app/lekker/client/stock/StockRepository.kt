package app.lekker.client.stock

import app.lekker.client.data.Cache
import app.lekker.client.data.Cached
import app.lekker.client.data.LekkerApi
import app.lekker.client.data.LiveUpdates
import app.lekker.stock.LocationDto
import app.lekker.stock.StockEventDto
import app.lekker.stock.StockInput
import app.lekker.stock.StockItemDto
import app.lekker.stock.StockPatch
import app.lekker.stock.UseRequest

private const val TOPIC = "stock"

/** The freezer and fridge part of the server's API. */
class StockRepository(private val cache: Cache, private val api: LekkerApi, private val live: LiveUpdates) {
    fun places(): Cached<List<LocationDto>> = cache.of("/api/storage", TOPIC)

    fun items(): Cached<List<StockItemDto>> = cache.of("/api/stock", TOPIC)

    fun history(): Cached<List<StockEventDto>> = cache.of("/api/stock/history", TOPIC)

    /** Shows straight away that some of [item] has been used. */
    fun use(item: StockItemDto, amount: Double) {
        val left = item.using(amount)
        items().change({ list -> list.mapNotNull { if (it.id == item.id) left else it } }) {
            api.post<Unit, UseRequest>("/api/stock/${item.id}/use", UseRequest(item.quantity - (left?.quantity ?: 0.0)))
        }
    }

    suspend fun add(input: StockInput) {
        api.post<StockItemDto, StockInput>("/api/stock", input)
        live.changed(TOPIC)
    }

    suspend fun edit(id: Long, patch: StockPatch) {
        api.patch<StockItemDto, StockPatch>("/api/stock/$id", patch)
        live.changed(TOPIC)
    }

    suspend fun throwOut(id: Long) {
        api.delete("/api/stock/$id")
        live.changed(TOPIC)
    }
}

/** What's left after using some of an item, or null when that was all of it. */
fun StockItemDto.using(amount: Double): StockItemDto? = (quantity - amount).takeIf { it > 1e-9 }?.let { copy(quantity = it) }
