package app.lekker.client.stock.domain

import app.lekker.client.domain.Fetched
import app.lekker.stock.LocationDto
import app.lekker.stock.StockEventDto
import app.lekker.stock.StockInput
import app.lekker.stock.StockItemDto
import app.lekker.stock.StockPatch

/** What's in the freezer, fridge and cupboard. */
interface StockRepository {
    fun places(): Fetched<List<LocationDto>>

    fun items(): Fetched<List<StockItemDto>>

    fun history(): Fetched<List<StockEventDto>>

    /** Uses [amount] of an item, or what's left of it when that's less. */
    fun use(item: StockItemDto, amount: Double)

    /** Puts something in a [place]. The [name] and photo are for showing it until the server answers. */
    suspend fun add(input: StockInput, place: LocationDto, name: String, recipeCoverPhotoId: Long?)

    /** Changes an item, which may move it to another [place]. */
    suspend fun edit(item: StockItemDto, patch: StockPatch, place: LocationDto?)

    suspend fun throwOut(item: StockItemDto)
}
