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

    /** Shows straight away that some of [item] has been used. */
    fun use(item: StockItemDto, amount: Double)

    suspend fun add(input: StockInput)

    suspend fun edit(id: Long, patch: StockPatch)

    suspend fun throwOut(id: Long)
}
