package app.lekker.client.offline

import app.lekker.client.data.lekkerJson
import app.lekker.client.plan.eaten
import app.lekker.client.shopping.toItem
import app.lekker.client.shoppingItem
import app.lekker.plan.MealDto
import app.lekker.plan.MealPatch
import app.lekker.shopping.AddedItems
import app.lekker.shopping.ShoppingItemDto
import app.lekker.shopping.ShoppingItemInput
import app.lekker.shopping.ShoppingItemPatch
import app.lekker.shopping.ShoppingListDetail
import app.lekker.stock.StockItemDto
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ChangesTest {
    private val milk = shoppingItem(1, "Milk")
    private val rice = shoppingItem(2, "Rice").copy(checkIfNeeded = true)
    private val list = ShoppingListDetail(1, "Shopping", items = listOf(milk, rice), recent = emptyList())
    private val curry = StockItemDto(5, 1, "Freezer", "freezer", "Curry", quantity = 3.0, addedAt = "2026-12-01")
    private val meal = MealDto(7, "2026-12-22", "dinner", "Curry", stockItemId = 5, servings = 2)
    private val week = "2026-12-21".."2026-12-27"

    private fun add(vararg names: String): AddItems {
        val inputs = names.map { ShoppingItemInput(name = it) }
        return AddItems(1, inputs, inputs.map { it.toItem(1, it.name!!) })
    }

    /** Every change comes out the same when the server's data already has it. */
    private fun ShoppingListDetail.with(change: Change) = change.onList(this).also { assertEquals(it, change.onList(it)) }
    private fun List<StockItemDto>.with(change: Change) = change.onStock(this).also { assertEquals(it, change.onStock(it)) }
    private fun List<MealDto>.planned(change: Change) = change.onMeals(this, week).also { assertEquals(it, change.onMeals(it, week)) }

    @Test
    fun ticksAndPutsBack() {
        val ticked = list.with(CheckItem(rice, shopId = null))
        assertEquals(listOf(milk), ticked.items)
        assertEquals(listOf("Rice"), ticked.recent.map { it.name })
        assertEquals(listOf(milk, rice.copy(checkIfNeeded = false)), ticked.with(UncheckItem(rice)).items)
    }

    @Test
    fun addsNoSecondRowForTheSameThing() {
        assertEquals(listOf("Milk", "Rice", "Bread"), list.with(add("milk", "Bread")).items.map { it.name })
        // Added by hand, so there's nothing left to check.
        assertTrue(list.with(add("Rice")).items.none { it.checkIfNeeded })
    }

    @Test
    fun movesAnItemToAnotherList() {
        val move = EditItem(milk, ShoppingItemPatch(listId = 2))
        assertEquals(listOf(rice), list.with(move).items)
        val other = ShoppingListDetail(2, "Aldi", items = emptyList(), recent = emptyList())
        assertEquals(listOf(milk.copy(listId = 2)), other.with(move).items)
    }

    @Test
    fun takesPortionsOutOfTheFreezer() {
        val stock = listOf(curry)
        assertEquals(2.0, stock.with(UseStock(curry, 1.0, 2.0)).single().quantity)
        assertEquals(emptyList(), stock.with(UseStock(curry, 3.0, null)))
        assertEquals(1.0, stock.with(meal.eaten(true, stock)).single().quantity)
        assertEquals(stock, stock.with(meal.eaten(false, stock)))
    }

    @Test
    fun movesMealsInAndOutOfTheDaysShown() {
        val pie = MealDto(8, "2026-12-24", "dinner", "Pie")
        val swapped = listOf(meal, pie).planned(MoveMeal(meal, "2026-12-24", swap = true))
        assertEquals(listOf("2026-12-24", "2026-12-22"), swapped.map { it.date })
        assertEquals(listOf(pie), listOf(meal, pie).planned(EditMeal(meal, MealPatch(date = "2026-12-30"))))
        val later = meal.copy(date = "2026-12-30")
        assertEquals(listOf(pie, meal), listOf(pie).planned(MoveMeal(later, meal.date, swap = false)))
    }

    @Test
    fun givesWhatWasAddedItsRealIds() {
        val change = add("Milk", "Bread")
        fun saved(id: Long, name: String): ShoppingItemDto = shoppingItem(id, name)
        val ids = change.realIds(lekkerJson.encodeToJsonElement(AddedItems.serializer(), AddedItems(listOf(saved(1, "Milk"), saved(9, "Bread")))))
        assertEquals(listOf(1L, 9L), change.rows.map { ids[it.id] })
        val bread = change.rows[1]
        val tick = CheckItem(bread, shopId = null)
        assertTrue(tick.needs(change))
        assertEquals(tick.copy(item = bread.copy(id = 9)), tick.withIds(ids))
    }
}
