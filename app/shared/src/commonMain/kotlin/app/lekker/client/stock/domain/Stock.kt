package app.lekker.client.stock.domain

import app.lekker.stock.StockItemDto

/** What's left after using some of an item, or null when that was all of it. */
fun StockItemDto.using(amount: Double): StockItemDto? = (quantity - amount).takeIf { it > 1e-9 }?.let { copy(quantity = it) }
