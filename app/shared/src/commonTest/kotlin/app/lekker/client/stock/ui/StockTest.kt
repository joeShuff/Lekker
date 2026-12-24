package app.lekker.client.stock.ui

import app.lekker.client.stock.domain.using
import app.lekker.stock.StockEventDto
import app.lekker.stock.StockItemDto
import kotlin.test.Test
import kotlin.test.assertEquals

class StockTest {
    private val curry = StockItemDto(1, 1, "Freezer", "freezer", "Curry", quantity = 2.0, addedAt = "2026-12-01")

    @Test
    fun usesPortionsUntilNoneAreLeft() {
        assertEquals(1.0, curry.using(1.0)?.quantity)
        assertEquals(null, curry.using(1.0)?.using(1.0))
        assertEquals(null, curry.copy(quantity = 0.5).using(1.0))
    }

    @Test
    fun namesQuantities() {
        assertEquals("1 portion", quantityLabel(1.0, null, "metric"))
        assertEquals("1½ portions", quantityLabel(1.5, null, "metric"))
        assertEquals("500g", quantityLabel(500.0, "g", "metric"))
    }

    @Test
    fun tellsWhatHappened() {
        fun line(kind: String, by: String? = "Joe") =
            historyLine(StockEventDto(1, 1, "Curry", "Freezer", kind, 2.0, at = "2026-12-01", by = by), "metric")
        assertEquals("Joe put 2 portions of Curry in the freezer", line("added"))
        assertEquals("Joe moved 2 portions of Curry to the freezer", line("moved"))
        assertEquals("Someone used 2 portions of Curry from the freezer", line("used", by = null))
        assertEquals("Joe threw out 2 portions of Curry from the freezer", line("discarded"))
    }
}
