package app.lekker.shopping

import app.lekker.auth.Ctx
import app.lekker.core.EventBus
import app.lekker.core.MAX_BATCH
import app.lekker.core.badRequest
import app.lekker.core.db
import app.lekker.core.now
import app.lekker.history.HouseholdEventDetails
import app.lekker.history.HouseholdEventKind
import app.lekker.history.recordHousehold
import app.lekker.ingredients.INGREDIENTS
import app.lekker.recipes.getRecipe
import org.jetbrains.exposed.v1.jdbc.JdbcTransaction

/** Shops, shopping lists and their items. The only way the API and MCP reach this feature's data. */
class ShoppingService(private val events: EventBus) {
    // Shops

    suspend fun shops(ctx: Ctx) = db { listShops(ctx.householdId) }

    suspend fun createShop(ctx: Ctx, input: ShopInput) = shopChange(ctx) { createShop(ctx.householdId, input) }

    suspend fun renameShop(ctx: Ctx, id: Long, input: ShopInput) = shopChange(ctx) { renameShop(ctx.householdId, id, input) }

    suspend fun deleteShop(ctx: Ctx, id: Long) {
        db { deleteShop(ctx.householdId, id) }
        events.publish(ctx.householdId, SHOPPING)
    }

    suspend fun forgetShopOrder(ctx: Ctx, id: Long) {
        db { forgetShopOrder(ctx.householdId, id) }
        events.publish(ctx.householdId, SHOPPING)
    }

    private suspend fun shopChange(ctx: Ctx, change: JdbcTransaction.() -> Unit): List<ShopDto> {
        val shops = db {
            change()
            listShops(ctx.householdId)
        }
        events.publish(ctx.householdId, SHOPPING)
        return shops
    }

    // Lists

    suspend fun lists(ctx: Ctx) = db { listSummaries(ctx.householdId) }

    /** A list with its items in walking order for its shop, or for [shopId] when given. */
    suspend fun list(ctx: Ctx, id: Long, shopId: Long? = null) = db { listDetail(ctx.householdId, id, shopId) }

    /** One list ([id], or the first) plus every list's summary, read together. */
    suspend fun listWithOthers(ctx: Ctx, id: Long?): Pair<List<ShoppingListSummary>, ShoppingListDetail> = db {
        val lists = listSummaries(ctx.householdId)
        val listId = id ?: lists.firstOrNull()?.id ?: noLists()
        lists to listDetail(ctx.householdId, listId, null)
    }

    suspend fun createList(ctx: Ctx, input: ShoppingListInput): ShoppingListDetail {
        val detail = db {
            listDetail(ctx.householdId, createList(ctx.householdId, input), null).also { recordHousehold(ctx, HouseholdEventKind.LIST_ADDED, it.name) }
        }
        events.publish(ctx.householdId, SHOPPING)
        return detail
    }

    suspend fun updateList(ctx: Ctx, id: Long, input: ShoppingListInput): ShoppingListDetail {
        val detail = db {
            val before = requireList(ctx.householdId, id)[ShoppingLists.name]
            updateList(ctx.householdId, id, input)
            val after = listDetail(ctx.householdId, id, null)
            if (before != after.name) {
                recordHousehold(ctx, HouseholdEventKind.LIST_RENAMED, after.name, HouseholdEventDetails(changes = listOf(ItemChange("name", before, after.name))))
            }
            after
        }
        events.publish(ctx.householdId, SHOPPING)
        return detail
    }

    suspend fun deleteList(ctx: Ctx, id: Long) {
        db {
            deleteList(ctx.householdId, id)?.let { (name, items) ->
                recordHousehold(ctx, HouseholdEventKind.LIST_REMOVED, name, HouseholdEventDetails(items = items))
            }
        }
        events.publish(ctx.householdId, SHOPPING)
    }

    suspend fun clearChecked(ctx: Ctx, id: Long) {
        db {
            val name = requireList(ctx.householdId, id)[ShoppingLists.name]
            val items = clearChecked(ctx.householdId, id)
            if (items > 0) recordHousehold(ctx, HouseholdEventKind.LIST_CLEARED, name, HouseholdEventDetails(items = items))
        }
        events.publish(ctx.householdId, SHOPPING)
    }

    // Items

    suspend fun addItem(ctx: Ctx, listId: Long, input: ShoppingItemInput): ShoppingItemDto {
        val item = db { getItem(ctx.householdId, addItem(ctx, listId, input)) }
        events.publish(ctx.householdId, SHOPPING, item.id)
        return item
    }

    /** Adds several items in one go, to [listId] or the first list. Items that merge into one come back once. */
    suspend fun addItems(ctx: Ctx, listId: Long?, inputs: List<ShoppingItemInput>): List<ShoppingItemDto> {
        checkBatch(inputs)
        val items = db {
            val list = listId ?: firstList(ctx)
            inputs.map { addItem(ctx, list, it) }.distinct().map { getItem(ctx.householdId, it) }
        }
        events.publish(ctx.householdId, SHOPPING)
        return items
    }

    /** Puts a recipe's ingredients on a list, scaled to [servings]. Optional ones only when asked. */
    suspend fun addRecipe(ctx: Ctx, recipeId: Long, servings: Int?, includeOptional: Boolean, listId: Long?): List<ShoppingItemDto> {
        if (servings != null && servings !in 1..100) badRequest("servings should be between 1 and 100")
        val items = db {
            val recipe = getRecipe(ctx.householdId, recipeId)
            val scale = (servings ?: recipe.servings).toDouble() / recipe.servings.coerceAtLeast(1)
            val list = listId ?: firstList(ctx)
            recipe.ingredients.filter { !it.optional || includeOptional }.map {
                addItem(ctx, list, ShoppingItemInput(
                    ingredientId = it.ingredientId, amount = it.amount?.times(scale), unit = it.unit, recipeId = recipe.id,
                ))
            }.distinct().map { getItem(ctx.householdId, it) }
        }
        events.publish(ctx.householdId, SHOPPING)
        return items
    }

    suspend fun updateItem(ctx: Ctx, id: Long, patch: ShoppingItemPatch): ShoppingItemDto {
        val item = db {
            patchItem(ctx, id, patch)
            getItem(ctx.householdId, id)
        }
        events.publish(ctx.householdId, SHOPPING, id)
        // Filing a linked item under an aisle also files the ingredient there.
        if (patch.categoryId != null && item.ingredientId != null) events.publish(ctx.householdId, INGREDIENTS)
        return item
    }

    /** Ticks items off (recording each as bought, and the tick for [shopId]'s learned order if [learnOrder]) or puts them back. */
    suspend fun setChecked(ctx: Ctx, ids: List<Long>, checked: Boolean, shopId: Long? = null, learnOrder: Boolean = true): List<ShoppingItemDto> {
        checkBatch(ids)
        val items = db {
            ids.distinct().map { id ->
                if (checked) checkItem(ctx, id, shopId, learnOrder) else uncheckItem(ctx, id)
                getItem(ctx.householdId, id)
            }
        }
        if (ids.size == 1) events.publish(ctx.householdId, SHOPPING, ids.single()) else events.publish(ctx.householdId, SHOPPING)
        return items
    }

    /** What happened to an item since it was added, newest first. */
    suspend fun itemHistory(ctx: Ctx, id: Long) = db { itemHistory(ctx.householdId, id) }

    /** What happened on the household's lists lately, newest first. */
    suspend fun history(ctx: Ctx) = db { shoppingHistory(ctx.householdId) }

    /** Does the opposite of something in the history, if nothing since gets in the way. */
    suspend fun undo(ctx: Ctx, eventId: Long) {
        val undone = db { undoEvent(ctx, eventId) }
        events.publish(ctx.householdId, SHOPPING)
        if ("aisle" in undone.fields) events.publish(ctx.householdId, INGREDIENTS)
    }

    suspend fun deleteItem(ctx: Ctx, id: Long) {
        db { deleteItem(ctx, id) }
        events.publish(ctx.householdId, SHOPPING, id)
    }

    suspend fun suggestions(ctx: Ctx) = db { suggestions(ctx.householdId) }

    /** What was bought in the last [days] days, newest first; only names containing [query] when given. */
    suspend fun purchases(ctx: Ctx, days: Int, query: String? = null): List<PurchaseDto> {
        if (days !in 1..3650) badRequest("days should be between 1 and 3650")
        return db { listPurchases(ctx.householdId, now().minusDays(days.toLong()), query) }
    }

    suspend fun tags(ctx: Ctx) = db { shoppingTags(ctx.householdId) }

    private fun checkBatch(items: List<*>) {
        if (items.size > MAX_BATCH) badRequest("That's too many items at once. Send up to $MAX_BATCH")
    }

    private fun JdbcTransaction.firstList(ctx: Ctx): Long = listSummaries(ctx.householdId).firstOrNull()?.id ?: noLists()

    private fun noLists(): Nothing = badRequest("This household has no shopping lists yet")
}
