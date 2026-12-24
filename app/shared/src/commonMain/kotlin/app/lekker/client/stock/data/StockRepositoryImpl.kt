package app.lekker.client.stock.data

import app.lekker.client.data.Cache
import app.lekker.client.data.Cached
import app.lekker.client.domain.temporaryId
import app.lekker.client.domain.today
import app.lekker.client.offline.data.AddStock
import app.lekker.client.offline.data.DeleteStock
import app.lekker.client.offline.data.EditStock
import app.lekker.client.offline.data.Outbox
import app.lekker.client.offline.data.UseStock
import app.lekker.client.stock.domain.StockRepository
import app.lekker.client.stock.domain.using
import app.lekker.stock.LocationDto
import app.lekker.stock.StockEventDto
import app.lekker.stock.StockInput
import app.lekker.stock.StockItemDto
import app.lekker.stock.StockPatch

private const val TOPIC = "stock"

/** The freezer and fridge part of the server's API. */
class StockRepositoryImpl(private val cache: Cache, private val outbox: Outbox) : StockRepository {
    override fun places(): Cached<List<LocationDto>> = cache.of("/api/storage", TOPIC)

    override fun items(): Cached<List<StockItemDto>> = cache.of("/api/stock", TOPIC)

    override fun history(): Cached<List<StockEventDto>> = cache.of("/api/stock/history", TOPIC)

    override fun use(item: StockItemDto, amount: Double) {
        val left = item.using(amount)?.quantity
        outbox.send(UseStock(item, item.quantity - (left ?: 0.0), left))
    }

    override suspend fun add(input: StockInput, place: LocationDto, name: String, recipeCoverPhotoId: Long?) {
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

    override suspend fun edit(item: StockItemDto, patch: StockPatch, place: LocationDto?) {
        val moved = if (place == null) item else item.copy(locationId = place.id, locationName = place.name, locationKind = place.kind)
        outbox.save(EditStock(item, patch, moved))
    }

    override suspend fun throwOut(item: StockItemDto) {
        outbox.save(DeleteStock(item))
    }
}
