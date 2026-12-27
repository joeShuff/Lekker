package app.lekker.shopping

import kotlinx.serialization.Serializable

val PRIORITIES = setOf("normal", "urgent", "optional")

@Serializable
data class ShopDto(val id: Long, val name: String, val trips: Int = 0)

@Serializable
data class ShopInput(val name: String)

@Serializable
data class ShoppingListSummary(
    val id: Long,
    val name: String,
    val shopId: Long? = null,
    val uncheckedCount: Int = 0,
    val urgentCount: Int = 0,
)

@Serializable
data class ShoppingListInput(val name: String, val shopId: Long? = null)

@Serializable
data class ShoppingItemDto(
    val id: Long,
    val listId: Long,
    val name: String,
    val ingredientId: Long? = null,
    val amount: Double? = null,
    val unit: String? = null,
    val note: String? = null,
    val priority: String = "normal",
    /** Bulk stored and added by a recipe: see if there's enough at home before buying it. */
    val checkIfNeeded: Boolean = false,
    val tags: List<String> = emptyList(),
    val categoryId: Long? = null,
    val categoryName: String? = null,
    val recipeId: Long? = null,
    val recipeName: String? = null,
    val addedBy: String? = null,
    val createdAt: String,
    val checkedAt: String? = null,
    val checkedBy: String? = null,
)

@Serializable
data class ShoppingListDetail(
    val id: Long,
    val name: String,
    val shopId: Long? = null,
    /** The shop the order below is for. */
    val orderShopId: Long? = null,
    /** True when [items] are in a learned walking order rather than grouped by aisle. */
    val learnedOrder: Boolean = false,
    val items: List<ShoppingItemDto>,
    val recent: List<ShoppingItemDto>,
)

@Serializable
data class ShoppingItemInput(
    /** Free text like "2 l milk". Parsed into name, amount and unit when [name] is missing. */
    val text: String? = null,
    val name: String? = null,
    val ingredientId: Long? = null,
    val amount: Double? = null,
    val unit: String? = null,
    val note: String? = null,
    val priority: String? = null,
    val tags: List<String>? = null,
    val categoryId: Long? = null,
    val recipeId: Long? = null,
    /** The planned meals it's for, when shopping for the meal plan. Shown in the item's history. */
    val mealIds: List<Long>? = null,
)

@Serializable
data class ShoppingItemPatch(
    val name: String? = null,
    val amount: Double? = null,
    val clearAmount: Boolean = false,
    val unit: String? = null,
    val note: String? = null,
    val priority: String? = null,
    val tags: List<String>? = null,
    val categoryId: Long? = null,
    val clearCategory: Boolean = false,
    /** False once someone has looked and it does need buying. */
    val checkIfNeeded: Boolean? = null,
    val listId: Long? = null,
)

@Serializable
data class BulkItems(val items: List<ShoppingItemInput>)

@Serializable
data class CheckRequest(
    val shopId: Long? = null,
    /** False when the tick isn't someone walking round a shop, so it doesn't teach the shop's order. */
    val learnOrder: Boolean = true,
)

@Serializable
data class Suggestion(
    val name: String,
    val ingredientId: Long? = null,
    val categoryId: Long? = null,
    val unit: String? = null,
    val uses: Int = 0,
    /** How much it's been bought lately: +1 each time it's ticked off, halving every 30 days. Suggestions are ranked by it. */
    val score: Double = 0.0,
    /** Notes and tags it's been added with before, most recent first. */
    val variants: List<SuggestionVariant> = emptyList(),
)

@Serializable
data class SuggestionVariant(val note: String? = null, val tags: List<String> = emptyList())

/** Something that was ticked off a list. */
@Serializable
data class PurchaseDto(
    val name: String,
    val ingredientId: Long? = null,
    val amount: Double? = null,
    val unit: String? = null,
    val note: String? = null,
    val shopName: String? = null,
    val boughtBy: String? = null,
    val boughtAt: String,
)

/** One line of a shopping item's history. */
@Serializable
data class ItemEventDto(
    val id: Long,
    /** added, added_more (the same thing was added again), changed, ticked, unticked or removed. */
    val kind: String,
    /** Null when they've left. */
    val by: String? = null,
    val at: String,
    val details: ItemEventDetails = ItemEventDetails(),
    /** What the item was called at the time. */
    val name: String? = null,
    /** Whether it can still be undone. Only filled in for the history of all lists. */
    val canUndo: Boolean = false,
)

/** What's known about an event. Stored as it is here, so fields can be added but not renamed or removed. */
@Serializable
data class ItemEventDetails(
    /** The API key it came through, e.g. "Home Assistant". */
    val via: String? = null,
    /** How much was added. */
    val amount: Double? = null,
    val unit: String? = null,
    val wantedFor: List<WantedFor> = emptyList(),
    val changes: List<ItemChange> = emptyList(),
    /** Where it was ticked off. */
    val shopName: String? = null,
    /** The list it was on, as it was called then. Older events don't say. */
    val listName: String? = null,
    /** A removed item as it was, so it can be put back. Older events don't have it. */
    val item: ShoppingItemDto? = null,
    /** The earlier event this one was the undo of. */
    val undoes: UndoneEvent? = null,
)

@Serializable
data class UndoneEvent(val id: Long, val kind: String, val at: String)

/** A recipe an item was added for, with the day it's planned when it came from the meal plan. */
@Serializable
data class WantedFor(val name: String, val date: String? = null)

/** [field] is name, amount, note, priority, tags, aisle, checkIfNeeded or list. An amount also has its units. */
@Serializable
data class ItemChange(
    val field: String,
    val from: String? = null,
    val to: String? = null,
    val fromUnit: String? = null,
    val toUnit: String? = null,
)

@Serializable
data class AddedItems(val items: List<ShoppingItemDto>)
