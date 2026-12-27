package app.lekker.shopping

import app.lekker.auth.Ctx
import app.lekker.core.conflict
import app.lekker.core.iso
import app.lekker.core.notFound
import app.lekker.core.now
import app.lekker.ingredients.Categories
import app.lekker.ingredients.Ingredients
import app.lekker.ingredients.findIngredientByName
import app.lekker.recipes.Recipes
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.greater
import org.jetbrains.exposed.v1.core.greaterEq
import org.jetbrains.exposed.v1.core.inList
import org.jetbrains.exposed.v1.jdbc.JdbcTransaction
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.select
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update
import java.time.OffsetDateTime

/** The parts of an event that decide whether it can be undone. */
class ItemEvent(val id: Long, val itemId: Long, val kind: String, val details: ItemEventDetails) {
    /** The fields of the item it changed. */
    val fields: Set<String> = details.changes.map { it.field }.toSet() + when (kind) {
        // Older ones don't say what they changed, but it was mostly this.
        "added_more" -> setOf("amount")
        "ticked" -> setOf("checkIfNeeded")
        else -> emptySet()
    }
}

fun ResultRow.toEvent() = ItemEvent(
    this[ShoppingItemEvents.id].value, this[ShoppingItemEvents.itemId], this[ShoppingItemEvents.kind], this[ShoppingItemEvents.details],
)

/**
 * The ids of those [events] that can be undone: nothing that happened to the item since may be lost by it.
 * For each item, [events] should have everything that came after the ones asked about.
 */
fun JdbcTransaction.undoableEvents(householdId: Long, events: List<ItemEvent>): Set<Long> {
    val ticked = ShoppingItems.select(ShoppingItems.id, ShoppingItems.checkedAt)
        .where { (ShoppingItems.householdId eq householdId) and (ShoppingItems.id inList events.map { it.itemId }.distinct()) }
        .associate { it[ShoppingItems.id].value to (it[ShoppingItems.checkedAt] != null) }
    val lists = ShoppingLists.select(ShoppingLists.id).where { ShoppingLists.householdId eq householdId }.map { it[ShoppingLists.id].value }.toSet()
    return events.groupBy { it.itemId }.flatMap { (itemId, own) ->
        own.filter { e -> canUndo(e, own.filter { it.id > e.id }, ticked[itemId], lists) }.map { it.id }
    }.toSet()
}

/** [ticked] is null when the item is gone. */
private fun canUndo(event: ItemEvent, later: List<ItemEvent>, ticked: Boolean?, lists: Set<Long>): Boolean {
    fun since(vararg kinds: String) = later.any { it.kind in kinds }
    return when (event.kind) {
        "added" -> ticked == false && !since("added", "added_more", "removed")
        "ticked" -> ticked == true && !since("ticked", "unticked", "removed")
        "unticked" -> ticked == false && !since("ticked", "unticked", "removed")
        "removed" -> ticked == null && later.isEmpty() && event.details.item?.listId in lists
        else -> ticked != null && event.details.changes.isNotEmpty() && later.none { it.fields.any(event.fields::contains) }
    }
}

/** Does the opposite of an event in the history, which goes in the history too. Returns what was undone. */
fun JdbcTransaction.undoEvent(ctx: Ctx, eventId: Long): ItemEvent {
    // Locked, so two phones undoing it at once do it once.
    val row = ShoppingItemEvents.selectAll()
        .where { (ShoppingItemEvents.id eq eventId) and (ShoppingItemEvents.householdId eq ctx.householdId) }
        .forUpdate().singleOrNull() ?: notFound("That's not in the history")
    val event = row.toEvent()
    val id = event.itemId
    ShoppingItems.selectAll().where { (ShoppingItems.id eq id) and (ShoppingItems.householdId eq ctx.householdId) }.forUpdate().toList()
    val since = ShoppingItemEvents.selectAll()
        .where { (ShoppingItemEvents.itemId eq id) and (ShoppingItemEvents.id greaterEq eventId) }.map { it.toEvent() }
    if (eventId !in undoableEvents(ctx.householdId, since)) conflict("This can't be undone any more, as the item has changed since")
    when (event.kind) {
        "added" -> deleteItem(ctx, id)
        "ticked" -> uncheckItem(ctx, id)
        // Not someone walking round a shop, so it says nothing about the order.
        "unticked" -> checkItem(ctx, id, shopOverride = null, learnOrder = false)
        "removed" -> putBack(ctx, event.details.item!!)
        else -> revert(ctx, id, event.details.changes)
    }
    // Like a revert commit: both stay in the history, and the new one says what it undid.
    val new = ShoppingItemEvents.selectAll()
        .where { (ShoppingItemEvents.itemId eq id) and (ShoppingItemEvents.id greater since.maxOf { it.id }) }.singleOrNull()
    if (new != null) ShoppingItemEvents.update({ ShoppingItemEvents.id eq new[ShoppingItemEvents.id] }) {
        it[details] = new[details].copy(undoes = UndoneEvent(event.id, event.kind, row[at].iso()))
    }
    return event
}

/** Puts a removed item back as it was, under its old id so its history carries on. */
private fun JdbcTransaction.putBack(ctx: Ctx, item: ShoppingItemDto) {
    val householdId = ctx.householdId
    fun lastBy(kind: String) = ShoppingItemEvents.select(ShoppingItemEvents.userId)
        .where { (ShoppingItemEvents.itemId eq item.id) and (ShoppingItemEvents.kind eq kind) }
        .orderBy(ShoppingItemEvents.id to SortOrder.DESC).firstOrNull()?.get(ShoppingItemEvents.userId)
    // What it pointed at may have been deleted in the meantime.
    val ingredient = item.ingredientId?.takeIf { i -> Ingredients.selectAll().where { (Ingredients.id eq i) and (Ingredients.householdId eq householdId) }.any() }
    val category = item.categoryId?.takeIf { c -> Categories.selectAll().where { (Categories.id eq c) and (Categories.householdId eq householdId) }.any() }
    val recipe = item.recipeId?.takeIf { r -> Recipes.selectAll().where { (Recipes.id eq r) and (Recipes.householdId eq householdId) }.any() }
    ShoppingItems.insert {
        it[id] = item.id
        it[listId] = item.listId
        it[ShoppingItems.householdId] = householdId
        it[name] = item.name
        it[ingredientId] = ingredient
        it[amount] = item.amount
        it[unit] = item.unit
        it[note] = item.note
        it[priority] = item.priority
        it[checkIfNeeded] = item.checkIfNeeded
        it[categoryId] = category
        it[recipeId] = recipe
        it[addedBy] = lastBy("added")
        it[createdAt] = OffsetDateTime.parse(item.createdAt)
        it[updatedAt] = now()
        it[checkedAt] = item.checkedAt?.let(OffsetDateTime::parse)
        it[checkedBy] = if (item.checkedAt != null) lastBy("ticked") else null
    }
    setTags(item.id, item.tags)
    recordEvent(ctx, item.id, "added", ItemEventDetails(amount = item.amount, unit = item.unit))
}

/** Sets the fields in [changes] back to what they were. */
private fun JdbcTransaction.revert(ctx: Ctx, id: Long, changes: List<ItemChange>) {
    val householdId = ctx.householdId
    val before = getItem(householdId, id)
    val was = changes.associateBy { it.field }
    // Aisles and lists are recorded by name.
    val aisle = was["aisle"]?.from?.let { name ->
        Categories.selectAll().where { (Categories.householdId eq householdId) and (Categories.name eq name) }.firstOrNull()?.get(Categories.id)?.value
            ?: conflict("This can't be undone, as there's no aisle called $name any more")
    }
    val list = was["list"]?.from?.let { name ->
        ShoppingLists.selectAll().where { (ShoppingLists.householdId eq householdId) and (ShoppingLists.name eq name) }.firstOrNull()?.get(ShoppingLists.id)?.value
            ?: conflict("This can't be undone, as there's no list called $name any more")
    }
    ShoppingItems.update({ ShoppingItems.id eq id }) {
        was["name"]?.from?.let { old ->
            it[name] = old
            if (!old.equals(before.name, ignoreCase = true)) it[ingredientId] = findIngredientByName(householdId, old)
        }
        was["amount"]?.let { c ->
            it[amount] = c.from?.toDouble()
            it[unit] = c.fromUnit
        }
        was["note"]?.let { c -> it[note] = c.from }
        was["priority"]?.from?.let { p -> it[priority] = p }
        was["checkIfNeeded"]?.let { c -> it[checkIfNeeded] = c.from == "true" }
        if ("aisle" in was) it[categoryId] = aisle
        if (list != null) it[listId] = list
        it[updatedAt] = now()
    }
    was["tags"]?.let { setTags(id, it.from?.split(", ") ?: emptyList()) }
    // Filing the item under an aisle filed its ingredient there too.
    if ("aisle" in was && before.ingredientId != null) {
        Ingredients.update({ (Ingredients.id eq before.ingredientId) and (Ingredients.householdId eq householdId) and (Ingredients.categoryId eq before.categoryId) }) {
            it[categoryId] = aisle
        }
    }
    val changed = changesSince(householdId, before)
    if (changed.isNotEmpty()) recordEvent(ctx, id, "changed", ItemEventDetails(changes = changed))
}
