package app.lekker.client.usesoon.domain

import app.lekker.client.domain.joinNames
import app.lekker.client.recipes.domain.Have
import app.lekker.usesoon.UseSoonItem
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.datetime.LocalDate

class UseSoonTest {
    private val today = LocalDate.parse("2026-12-24") // a Thursday

    private fun item(name: String, bestBy: String = "2026-12-24", since: String = "2026-12-19", keepDays: Int = 5, source: String = "shopping", recipeId: Long? = null) =
        UseSoonItem(source, 1, name, recipeId = recipeId, since = since, keepDays = keepDays, keepName = name, bestBy = bestBy)

    private val quiche = item("Quiche", "2026-12-22")
    private val broccoli = item("Broccoli")
    private val milk = item("Milk", "2026-12-25")
    private val grapes = item("Grapes", "2026-12-26")

    @Test
    fun joinsNames() {
        assertEquals("eggs", joinNames(listOf("eggs")))
        assertEquals("eggs, ham and milk", joinNames(listOf("eggs", "ham", "milk")))
        assertEquals("eggs, ham and 2 more", joinNames(listOf("eggs", "ham", "milk", "leeks"), 3))
    }

    @Test
    fun saysWhySomethingIsListed() {
        assertEquals("Bought Saturday, keeps about 5 days", whyText(broccoli, today))
        assertEquals("Bought 10 Dec, keeps about 1 day", whyText(item("Broccoli", since = "2026-12-10", keepDays = 1), today))
        val lasagne = item("Lasagne", since = "2026-12-23", keepDays = 2, source = "stock", recipeId = 3)
        assertEquals("In the fridge since yesterday, leftovers keep about 2 days", whyText(lasagne, today))
    }

    @Test
    fun groupsByDayAndSumsUpTheMostPressing() {
        assertEquals(listOf("Check it first", "Today", "By tomorrow", "By Saturday"), groupByDay(listOf(quiche, broccoli, milk, grapes), today).keys.toList())
        assertEquals("Check the quiche. Eat the broccoli today.", summary(listOf(quiche, broccoli, grapes), today))
        assertEquals("Eat the grapes by Saturday.", summary(listOf(grapes), today))
        assertEquals("Eat the milk by tomorrow.", summary(listOf(milk, grapes), today))
        assertEquals("Eat the Brussels sprouts today.", summary(listOf(item("Brussels sprouts")), today))
        assertEquals("", summary(emptyList(), today))
    }

    @Test
    fun saysWhenItWasBoughtAndHowLongItLasts() {
        assertEquals("Bought on Saturday 19 Dec at Lidl. Probably best eaten today.", aboutText(broccoli.copy(shopName = "Lidl"), today))
        assertEquals("Bought on Saturday 19 Dec. Probably best eaten by Saturday 26 Dec.", aboutText(grapes, today))
    }

    @Test
    fun findsMealsForEverythingButLeftovers() {
        val items = listOf(broccoli.copy(ingredientId = 7), grapes, item("Lasagne", source = "stock", recipeId = 3))
        assertEquals(listOf(Have.One(7), Have.Any("grapes")), haves(items))
    }
}
