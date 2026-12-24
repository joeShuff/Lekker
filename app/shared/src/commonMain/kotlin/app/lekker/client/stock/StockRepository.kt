package app.lekker.client.stock

import app.lekker.client.data.Cache
import app.lekker.client.data.Cached
import app.lekker.client.offline.AddStock
import app.lekker.client.offline.DeleteStock
import app.lekker.client.offline.EditStock
import app.lekker.client.offline.Outbox
import app.lekker.client.offline.UseStock
import app.lekker.client.offline.temporaryId
import app.lekker.client.ui.today
import app.lekker.stock.LocationDto
import app.lekker.stock.StockEventDto
import app.lekker.stock.StockInput
import app.lekker.stock.StockItemDto
import app.lekker.stock.StockPatch

private const val TOPIC = "stock"

/** The freezer and fridge part of the server's API. */
class StockRepository(private val cache: Cache, private val outbox: Outbox) {
    fun places(): Cached<List<LocationDto>> = cache.of("/api/storage", TOPIC)

    fun items(): Cached<List<StockItemDto>> = cache.of("/api/stock", TOPIC)

    fun history(): Cached<List<StockEventDto>> = cache.of("/api/stock/history", TOPIC)

    /** Uses [amount] of an item, or what's left of it when that's less. */
    fun use(item: StockItemDto, amount: Double) {
        val left = item.using(amount)?.quantity
        outbox.send(UseStock(item, item.quantity - (left ?: 0.0), left))
    }

    /** Puts something in a [place]. The [name] and photo are for showing it until the server answers. */
    suspend fun add(input: StockInput, place: LocationDto, name: String, recipeCoverPhotoId: Long?) {
        val row = StockItemDto(
            id = temporaryId(),
            locationId = place.id,
            locationName = place.name,
            locationKind = place.kind,
            name = name,
            recipeId = input.recipeId,
            recipeCoverPhotoId = recipeCoverPhotoId,
            quantity = input.quantity,
            unit = input.unit,
            note = input.note,
            addedAt = input.addedAt ?: today().toString(),
        )
        outbox.save(AddStock(input, row))
    }

    /** Changes an item, which may move it to another [place]. */
    suspend fun edit(item: StockItemDto, patch: StockPatch, place: LocationDto?) {
        val moved = if (place == null) item else item.copy(locationId = place.id, locationName = place.name, locationKind = place.kind)
        outbox.save(EditStock(item, patch, moved))
    }

    suspend fun throwOut(item: StockItemDto) {
        outbox.save(DeleteStock(item))
    }
}

/** What's left after using some of an item, or null when that was all of it. */
fun StockItemDto.using(amount: Double): StockItemDto? = (quantity - amount).takeIf { it > 1e-9 }?.let { copy(quantity = it) }
