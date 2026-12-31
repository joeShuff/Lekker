package app.lekker

import app.lekker.core.db
import app.lekker.core.now
import app.lekker.rebuy.RebuyList
import app.lekker.rebuy.findHabit
import app.lekker.shopping.Purchases
import app.lekker.shopping.ShoppingItemDto
import app.lekker.shopping.ShoppingListSummary
import io.ktor.client.HttpClient
import io.ktor.client.request.post
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.runBlocking
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RebuyTest {
    private val today = LocalDate.now()
    private fun habit(vararg daysAgo: Int) = findHabit(daysAgo.map { today.minusDays(it.toLong()) })

    private suspend fun HttpClient.add(name: String, vararg extra: Pair<String, Any?>): ShoppingItemDto {
        val list = getJson<List<ShoppingListSummary>>("/api/shopping-lists").first()
        return postJson("/api/shopping-lists/${list.id}/items", mapOf("name" to name, *extra))
    }

    /** Ticks [name] off the first list, as if it was bought on each of these days. */
    private suspend fun HttpClient.buy(name: String, vararg daysAgo: Int, amount: Double? = null, unit: String? = null) = daysAgo.forEach { ago ->
        val item = add(name, "amount" to amount, "unit" to unit)
        postJson<ShoppingItemDto>("/api/shopping-items/${item.id}/check")
        runBlocking {
            db {
                val last = Purchases.selectAll().maxOf { it[Purchases.id].value }
                Purchases.update({ Purchases.id eq last }) { it[boughtAt] = now().minusDays(ago.toLong()) }
            }
        }
    }

    private suspend fun HttpClient.rebuy() = getJson<RebuyList>("/api/rebuy")
    private suspend fun HttpClient.names() = rebuy().items.map { it.name }

    @Test
    fun `finds how often something is bought`() {
        assertEquals(28, habit(28, 56, 84)?.everyDays)
        assertEquals(7, habit(1, 7, 15, 22)?.everyDays)
        // One long gap, for a holiday, changes nothing.
        assertEquals(7, habit(5, 12, 40, 47, 54)?.everyDays)
        // Going back the next day is the same shop.
        assertEquals(14, habit(0, 1, 14, 15, 28)?.everyDays)
        // Only what's bought lately counts.
        assertEquals(14, habit(0, 14, 28, 42, 56, 70, 84, 98, 100, 102, 104, 106, 108, 110, 112, 114, 116, 118)?.everyDays)
    }

    @Test
    fun `makes nothing of too few or irregular trips`() {
        assertNull(habit())
        assertNull(habit(7, 14))
        assertNull(habit(7, 7, 14, 14))
        assertNull(habit(3, 10, 60))
        assertNull(habit(0, 2, 4, 6))
    }

    @Test
    fun `is due from a little early until it's clearly given up`() {
        val monthly = habit(0, 28, 56)!!
        assertFalse(monthly.isDue(today.plusDays(24)))
        assertTrue(monthly.isDue(today.plusDays(25)))
        assertTrue(monthly.isDue(today.plusDays(84)))
        assertFalse(monthly.isDue(today.plusDays(85)))
        val weekly = habit(0, 7, 14)!!
        assertFalse(weekly.isDue(today.plusDays(5)))
        assertTrue(weekly.isDue(today.plusDays(6)))
    }

    @Test
    fun `suggests what's due, most overdue first, until it's on a list`() = lekkerTest {
        val joe = signedIn()
        joe.buy("Coffee", 28, 56, 84, amount = 2.0, unit = "bag")
        joe.buy("Courgettes", 21, 14)
        joe.buy("courgette", 28)
        joe.buy("Milk", 2, 9, 16)
        joe.buy("Cake", 30)

        val (courgettes, coffee) = joe.rebuy().items.also { assertEquals(2, it.size) }
        assertEquals("Courgettes", courgettes.name)
        assertEquals(7, courgettes.everyDays)
        assertEquals("Coffee", coffee.name)
        assertEquals(listOf(28, 28), listOf(coffee.everyDays, coffee.daysSince))
        assertEquals(today.minusDays(28).toString(), coffee.lastBought)
        assertEquals(2.0 to "bag", coffee.amount to coffee.unit)

        val item = joe.add("courgette")
        assertEquals(listOf("Coffee"), joe.names())
        // Bought, so it isn't due any more.
        joe.postJson<ShoppingItemDto>("/api/shopping-items/${item.id}/check")
        assertEquals(listOf("Coffee"), joe.names())
    }

    @Test
    fun `leaves out an amount that changes`() = lekkerTest {
        val joe = signedIn()
        joe.buy("Rice", 28, 56, amount = 1.0, unit = "kg")
        joe.buy("Rice", 84, amount = 500.0, unit = "g")
        assertNull(joe.rebuy().items.single().amount)
    }

    @Test
    fun `can be put off, hidden and shown again`() = lekkerTest {
        val joe = signedIn()
        joe.buy("Coffee", 28, 56, 84)
        assertEquals(7, joe.rebuy().items.single().snoozeDays)

        assertEquals(HttpStatusCode.NoContent, joe.post("/api/rebuy/snooze") { jsonBody(obj("name" to "coffees", "days" to 7)) }.status)
        assertEquals(emptyList(), joe.names())
        assertEquals(emptyList(), joe.rebuy().hidden)
        assertEquals(HttpStatusCode.BadRequest, joe.post("/api/rebuy/snooze") { jsonBody(obj("name" to "Coffee", "days" to 0)) }.status)

        joe.putJson<Unit>("/api/rebuy/hidden", obj("name" to "Coffee", "hidden" to true))
        assertEquals(RebuyList(emptyList(), listOf("Coffee")), joe.rebuy())
        joe.putJson<Unit>("/api/rebuy/hidden", obj("name" to "Coffee", "hidden" to false))
        assertEquals(listOf("Coffee"), joe.names())
    }
}
