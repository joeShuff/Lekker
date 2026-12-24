package app.lekker.client.offline.data

import app.lekker.stock.StockInput
import app.lekker.stock.StockItemDto
import app.lekker.stock.StockPatch
import app.lekker.stock.UseRequest
import kotlinx.serialization.Serializable

/** Puts something away. [row] is how it'll probably look. */
@Serializable
data class AddStock(val input: StockInput, val row: StockItemDto) : Change() {
    override val label get() = "Put ${row.name} away"
    override val added get() = listOf(row.id)
    override fun request() = Request("POST", "/api/stock", json(input))
    override fun onStock(stock: List<StockItemDto>) = if (stock.any { it.id == row.id }) stock else stock + row
}

/** Uses some of what's put away, which leaves [left] of it, or nothing. */
@Serializable
data class UseStock(val item: StockItemDto, val quantity: Double, val left: Double?) : Change() {
    override val label get() = "Use ${item.name}"
    override fun request() = Request("POST", "/api/stock/${item.id}/use", json(UseRequest(quantity)))
    override fun onStock(stock: List<StockItemDto>) = stock.leaving(item.id, left)
}

/** Changes the fields of [item] that are set in [patch]. [place] is the item as it would look in its new place. */
@Serializable
data class EditStock(val item: StockItemDto, val patch: StockPatch, val place: StockItemDto = item) : Change() {
    override val label get() = "Change ${item.name}"
    override fun request() = Request("PATCH", "/api/stock/${item.id}", json(patch))

    override fun onStock(stock: List<StockItemDto>) = stock.map { old ->
        if (old.id != item.id) return@map old
        val moved = if (patch.locationId == null) old
        else old.copy(locationId = place.locationId, locationName = place.locationName, locationKind = place.locationKind)
        moved.copy(
            name = patch.name ?: old.name,
            quantity = patch.quantity ?: old.quantity,
            note = if (patch.note != null) patch.note.orNoNote() else old.note,
            addedAt = patch.addedAt ?: old.addedAt,
        )
    }
}

@Serializable
data class DeleteStock(val item: StockItemDto) : Change() {
    override val label get() = "Throw out ${item.name}"
    override fun request() = Request("DELETE", "/api/stock/${item.id}")
    override fun onStock(stock: List<StockItemDto>) = stock.filter { it.id != item.id }
}

/** With no more than [left] of an item, so it's right whether or not the server has already taken some out. */
internal fun List<StockItemDto>.leaving(id: Long, left: Double?) = mapNotNull {
    when {
        it.id != id -> it
        left == null -> null
        else -> it.copy(quantity = minOf(it.quantity, left))
    }
}
