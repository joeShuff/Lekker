package app.lekker.client.shopping.domain

import app.lekker.shopping.ItemChange
import app.lekker.shopping.ItemEventDetails
import app.lekker.shopping.ItemEventDto
import app.lekker.shopping.WantedFor
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone

class ItemHistoryTest {
    private fun event(kind: String, details: ItemEventDetails = ItemEventDetails(), by: String? = "Joe") =
        ItemEventDto(1, kind, by, "2026-12-24T10:33:00Z", details)

    private fun change(field: String, from: String? = null, to: String? = null, fromUnit: String? = null, toUnit: String? = null) =
        event("changed", ItemEventDetails(changes = listOf(ItemChange(field, from, to, fromUnit, toUnit)))).lines("metric").single()

    @Test
    fun saysWhoAddedItHowMuchAndForWhichMeals() {
        val meals = listOf(WantedFor("Chilli", "2026-12-26"), WantedFor("Tacos", "2026-12-28"))
        val added = event("added", ItemEventDetails(amount = 500.0, unit = "g", wantedFor = meals))
        assertEquals("Added by Joe", added.title)
        assertEquals(listOf("Amount: 500g", "From the meal plan, for Chilli on Sat 26 Dec and Tacos on Mon 28 Dec"), added.lines("metric"))
        assertEquals(listOf("For Chilli"), event("added_more", ItemEventDetails(wantedFor = listOf(WantedFor("Chilli")))).lines("metric"))
    }

    @Test
    fun namesTheAssistantAndTheShop() {
        assertEquals("Added by Joe through Home Assistant", event("added", ItemEventDetails(via = "Home Assistant")).title)
        val ticked = event("ticked", ItemEventDetails(shopName = "Lidl"), by = null)
        assertEquals("Ticked off" to listOf("At Lidl"), ticked.title to ticked.lines("metric"))
    }

    @Test
    fun putsChangesIntoWords() {
        assertEquals("Amount changed from 1kg to 1500g", change("amount", "1.0", "1500.0", "kg", "g"))
        assertEquals("Details set to ripe", change("note", to = "ripe"))
        assertEquals("Tags removed (was aldi)", change("tags", from = "aldi"))
        assertEquals("Priority changed from normal to if seen", change("priority", "normal", "optional"))
        assertEquals("Aisle changed from Bakery to Other", change("aisle", from = "Bakery"))
        assertEquals("Checked, and it is needed", change("checkIfNeeded", "true", "false"))
    }

    @Test
    fun namesTodayAndYesterday() {
        fun on(day: String) = eventTime("2026-12-24T09:05:00Z", LocalDate.parse(day), TimeZone.UTC)
        assertEquals(listOf("Today, 09:05", "Yesterday, 09:05", "24 Dec, 09:05"), listOf("2026-12-24", "2026-12-25", "2026-12-30").map(::on))
    }
}
