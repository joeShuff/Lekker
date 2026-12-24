package app.lekker.client.offline.data

import app.lekker.client.shopping.domain.sameItemName
import app.lekker.shopping.AddedItems
import app.lekker.shopping.BulkItems
import app.lekker.shopping.CheckRequest
import app.lekker.shopping.ShoppingItemDto
import app.lekker.shopping.ShoppingItemInput
import app.lekker.shopping.ShoppingItemPatch
import app.lekker.shopping.ShoppingListDetail
import kotlin.time.Clock
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

/** Adds items to a list. [rows] are how they'll probably look, one for each of [inputs]. */
@Serializable
data class AddItems(val listId: Long, val inputs: List<ShoppingItemInput>, val rows: List<ShoppingItemDto>) : Change() {
    override val label get() = "Add " + (rows.singleOrNull()?.name ?: "${rows.size} items")
    override val added get() = rows.map { it.id }

    override fun request() = Request("POST", "/api/shopping-lists/$listId/items/bulk", json(BulkItems(inputs)))

    /** Some can come back put together, so they're matched by what they are. */
    override fun realIds(answer: JsonElement): Map<Long, Long> {
        val items = answer.read<AddedItems>().items
        return rows.mapNotNull { row ->
            val item = items.singleOrNull().takeIf { rows.size == 1 }
                ?: items.find { row.ingredientId != null && it.ingredientId == row.ingredientId }
                ?: items.find { sameItemName(row.name, it.name) }
            item?.let { row.id to it.id }
        }.toMap()
    }

    override fun onList(list: ShoppingListDetail) = if (list.id == listId) rows.fold(list, ShoppingListDetail::adding) else list
}

@Serializable
data class CheckItem(val item: ShoppingItemDto, val shopId: Long?, val at: String = Clock.System.now().toString()) : Change() {
    override val label get() = "Tick off ${item.name}"
    override fun request() = Request("POST", "/api/shopping-items/${item.id}/check", json(CheckRequest(shopId)))

    override fun onList(list: ShoppingListDetail): ShoppingListDetail {
        val found = list.items.find { it.id == item.id } ?: return list
        return list.without(item.id).let { it.copy(recent = listOf(found.copy(checkIfNeeded = false, checkedAt = at)) + it.recent) }
    }
}

@Serializable
data class UncheckItem(val item: ShoppingItemDto) : Change() {
    override val label get() = "Put ${item.name} back"
    override fun request() = Request("POST", "/api/shopping-items/${item.id}/uncheck")

    override fun onList(list: ShoppingListDetail): ShoppingListDetail {
        val found = list.recent.find { it.id == item.id } ?: return list
        return list.without(item.id).let { it.copy(items = it.items + found.copy(checkedAt = null, checkedBy = null)) }
    }
}

@Serializable
data class DeleteItem(val item: ShoppingItemDto) : Change() {
    override val label get() = "Remove ${item.name}"
    override fun request() = Request("DELETE", "/api/shopping-items/${item.id}")
    override fun onList(list: ShoppingListDetail) = list.without(item.id)
}

/** Changes the fields of [item] that are set in [patch]. */
@Serializable
data class EditItem(val item: ShoppingItemDto, val patch: ShoppingItemPatch, val aisle: String? = null) : Change() {
    override val label get() = "Change ${item.name}"
    override fun request() = Request("PATCH", "/api/shopping-items/${item.id}", json(patch))

    override fun onList(list: ShoppingListDetail): ShoppingListDetail {
        if (patch.listId != null && patch.listId != list.id) return list.without(item.id)
        if ((list.items + list.recent).none { it.id == item.id }) {
            return if (patch.listId == list.id) list.copy(items = list.items + edited(item)) else list
        }
        fun edit(items: List<ShoppingItemDto>) = items.map { if (it.id == item.id) edited(it) else it }
        return list.copy(items = edit(list.items), recent = edit(list.recent))
    }

    private fun edited(old: ShoppingItemDto) = old.copy(
        listId = patch.listId ?: old.listId,
        name = patch.name ?: old.name,
        amount = if (patch.clearAmount) null else patch.amount ?: old.amount,
        unit = if (patch.clearAmount) null else patch.unit ?: old.unit,
        note = if (patch.note != null) patch.note.orNoNote() else old.note,
        priority = patch.priority ?: old.priority,
        tags = patch.tags?.let(::cleanTags) ?: old.tags,
        categoryId = if (patch.clearCategory) null else patch.categoryId ?: old.categoryId,
        categoryName = if (patch.clearCategory) null else if (patch.categoryId != null) aisle else old.categoryName,
        checkIfNeeded = patch.checkIfNeeded ?: old.checkIfNeeded,
    )
}

/** Forgets what was bought lately. */
@Serializable
data class ClearBought(val listId: Long) : Change() {
    override val label get() = "Clear recently bought"
    override fun request() = Request("POST", "/api/shopping-lists/$listId/clear-checked")
    override fun onList(list: ShoppingListDetail) = if (list.id == listId) list.copy(recent = emptyList()) else list
}

private fun ShoppingListDetail.without(id: Long) = copy(items = items.filter { it.id != id }, recent = recent.filter { it.id != id })

/** With [item] on the list, unless the same thing is there already: the server adds the amounts together. */
private fun ShoppingListDetail.adding(item: ShoppingItemDto): ShoppingListDetail {
    if ((items + recent).any { it.id == item.id }) return this
    val same = items.find { it.isSameAs(item) }
    if (same != null) {
        // Added by hand, it's needed, so there's nothing left to check.
        if (!same.checkIfNeeded || item.checkIfNeeded) return this
        return copy(items = items.map { if (it == same) it.copy(checkIfNeeded = false) else it })
    }
    // File it under its aisle straight away if another item already shows that aisle's name.
    val aisle = item.categoryName ?: (items + recent).find { it.categoryId != null && it.categoryId == item.categoryId }?.categoryName
    return copy(items = items + item.copy(categoryName = aisle))
}

private fun ShoppingItemDto.isSameAs(other: ShoppingItemDto) =
    sameItemName(other.name, name) && plainNote() == other.plainNote() && cleanTags(tags) == cleanTags(other.tags)

/** The note without what the server adds when it puts items together ("+ 2 tins"). */
private fun ShoppingItemDto.plainNote() = note.orEmpty().trim().lowercase().split("; ").filterNot { it.startsWith("+ ") }.joinToString("; ")

private fun cleanTags(tags: List<String>) = tags.map { it.trim().lowercase() }.filter { it.isNotEmpty() }.distinct().sorted()
