package app.lekker.shopping

import app.lekker.auth.Ctx
import app.lekker.core.iso
import app.lekker.core.notFound
import app.lekker.core.now
import app.lekker.household.Users
import app.lekker.plan.MealPlan
import app.lekker.recipes.Recipes
import org.jetbrains.exposed.v1.core.JoinType
import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.inList
import org.jetbrains.exposed.v1.jdbc.JdbcTransaction
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.select
import org.jetbrains.exposed.v1.jdbc.selectAll
import java.time.OffsetDateTime

/** Adds a line to an item's history, done by [ctx]'s user. The item has to be there still, as the line keeps its name. */
fun JdbcTransaction.recordEvent(ctx: Ctx, itemId: Long, kind: String, details: ItemEventDetails = ItemEventDetails(), at: OffsetDateTime = now()) {
    val item = ShoppingItems.select(ShoppingItems.name, ShoppingItems.ingredientId).where { ShoppingItems.id eq itemId }.single()
    ShoppingItemEvents.insert {
        it[householdId] = ctx.householdId
        it[name] = item[ShoppingItems.name]
        it[ingredientId] = item[ShoppingItems.ingredientId]
        it[ShoppingItemEvents.itemId] = itemId
        it[ShoppingItemEvents.kind] = kind
        it[userId] = ctx.userId
        it[ShoppingItemEvents.at] = at
        it[ShoppingItemEvents.details] = details.copy(via = ctx.via)
    }
}

/** What an item is being added for: the planned meals, or else the recipe. */
fun JdbcTransaction.wantedFor(householdId: Long, input: ShoppingItemInput): List<WantedFor> {
    val meals = if (input.mealIds.isNullOrEmpty()) emptyList() else MealPlan.selectAll()
        .where { (MealPlan.id inList input.mealIds) and (MealPlan.householdId eq householdId) }
        .orderBy(MealPlan.date to SortOrder.ASC, MealPlan.id to SortOrder.ASC)
        .map { WantedFor(it[MealPlan.title], it[MealPlan.date].toString()) }
    if (meals.isNotEmpty() || input.recipeId == null) return meals
    return Recipes.select(Recipes.name).where { (Recipes.id eq input.recipeId) and (Recipes.householdId eq householdId) }
        .map { WantedFor(it[Recipes.name]) }
}

/** What's different about an item after an edit. */
fun itemChanges(before: ShoppingItemDto, after: ShoppingItemDto, listName: (Long) -> String): List<ItemChange> = buildList {
    fun changed(field: String, from: String?, to: String?) {
        if (from != to) add(ItemChange(field, from, to))
    }
    changed("name", before.name, after.name)
    if (before.amount != after.amount || (after.amount != null && before.unit != after.unit)) {
        add(ItemChange("amount", before.amount?.toString(), after.amount?.toString(), before.unit, after.unit))
    }
    changed("note", before.note, after.note)
    changed("priority", before.priority, after.priority)
    changed("tags", before.tags.joinToString(", ").ifEmpty { null }, after.tags.joinToString(", ").ifEmpty { null })
    changed("aisle", before.categoryName, after.categoryName)
    changed("checkIfNeeded", before.checkIfNeeded.toString(), after.checkIfNeeded.toString())
    if (before.listId != after.listId) add(ItemChange("list", listName(before.listId), listName(after.listId)))
}

/** Everything that has happened to an item that's still on a list, newest first. Older history is only in the database. */
fun JdbcTransaction.itemHistory(householdId: Long, id: Long): List<ItemEventDto> {
    ShoppingItems.select(ShoppingItems.id).where { (ShoppingItems.id eq id) and (ShoppingItems.householdId eq householdId) }
        .singleOrNull() ?: notFound("Item not found")
    return ShoppingItemEvents.join(Users, JoinType.LEFT, ShoppingItemEvents.userId, Users.id)
        .selectAll().where { ShoppingItemEvents.itemId eq id }
        .orderBy(ShoppingItemEvents.at to SortOrder.DESC, ShoppingItemEvents.id to SortOrder.DESC)
        .map {
            ItemEventDto(
                id = it[ShoppingItemEvents.id].value,
                kind = it[ShoppingItemEvents.kind],
                by = it.getOrNull(Users.displayName),
                at = it[ShoppingItemEvents.at].iso(),
                details = it[ShoppingItemEvents.details],
            )
        }
}
