package app.lekker.client.shopping.domain

import app.lekker.shopping.Suggestion
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The same cases as the web app's quickAdd.test.ts. */
class QuickAddTest {
    @Test
    fun readsAnAmountAndUnit() {
        assertEquals(Typed("semi-skimmed milk", 2.0, "l"), roughParse("2 l semi-skimmed milk"))
        assertEquals(Typed("milk", 1.5, "l"), roughParse("1,5l milk"))
        assertEquals(Typed("courgettes", 2.0), roughParse("2 courgettes"))
        assertEquals(Typed("bananas"), roughParse("bananas"))
    }

    @Test
    fun matchesSimplePlurals() {
        assertTrue(sameItemName("cherry tomato", "Cherry tomatoes"))
        assertTrue(sameItemName("berries", "berry"))
        assertFalse(sameItemName("milk", "oat milk"))
    }

    @Test
    fun findsSuggestionsAsYouType() {
        val all = listOf("Elastic bands" to 9, "Bandages" to 1, "Bananas" to 5, "Milk" to 3, "Oat milk" to 4, "Turban" to 0)
            .map { (name, score) -> Suggestion(name, score = score.toDouble()) }
        fun names(text: String, limit: Int = 8) = matchSuggestions(all, text, limit).suggestions.map { it.name }
        assertEquals(listOf("Bananas", "Bandages", "Elastic bands", "Turban"), names("ban"))
        assertEquals(Matches("2 l", listOf(all[3], all[4])), matchSuggestions(all, "2 l mil"))
        assertEquals(emptyList(), names("  "))
        assertEquals(2, names("ban", limit = 2).size)
    }
}
