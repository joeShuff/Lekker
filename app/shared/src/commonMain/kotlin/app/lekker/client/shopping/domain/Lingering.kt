package app.lekker.client.shopping.domain

import app.lekker.shopping.ShoppingItemDto

/** An item that was just ticked, and the ids that were shown above it, top first, to keep its place. */
data class Lingering(val item: ShoppingItemDto, val above: List<Long>)

/** Puts [lingering] items back among these where they were. One that is in both keeps its place but shows the fresh copy. */
fun List<ShoppingItemDto>.withLingering(lingering: List<Lingering>): List<ShoppingItemDto> {
    val kept = lingering.map { it.item.id }.toSet()
    val result = filterTo(mutableListOf()) { it.id !in kept }
    for ((item, above) in lingering) {
        val places = result.withIndex().associate { (index, i) -> i.id to index }
        val neighbour = above.lastOrNull { it in places }
        result.add(neighbour?.let { places.getValue(it) + 1 } ?: 0, find { it.id == item.id } ?: item)
    }
    return result
}
