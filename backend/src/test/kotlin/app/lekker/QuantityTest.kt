package app.lekker

import app.lekker.units.formatQuantity
import kotlin.test.Test
import kotlin.test.assertEquals

/** The same cases as the web app's units.test.ts. */
class QuantityTest {
    @Test
    fun `leaves metric alone in a metric household`() {
        assertEquals("500g", formatQuantity(500.0, "g", "metric"))
        assertEquals("1500g", formatQuantity(1500.0, "g", "metric"))
        assertEquals("1.5kg", formatQuantity(1.5, "kg", "metric"))
    }

    @Test
    fun `converts between systems`() {
        assertEquals("454g", formatQuantity(1.0, "lb", "metric"))
        assertEquals("1.2l", formatQuantity(5.0, "cup", "metric"))
        assertEquals("3.53 oz", formatQuantity(100.0, "g", "imperial"))
        assertEquals("1.1 lb", formatQuantity(500.0, "g", "imperial"))
    }

    @Test
    fun `keeps spoons and counts with fractions`() {
        assertEquals("½ tsp", formatQuantity(0.5, "tsp", "imperial"))
        assertEquals("3 cloves", formatQuantity(3.0, "clove", "metric"))
        assertEquals("1½", formatQuantity(1.5, "pc", "metric"))
        assertEquals("2", formatQuantity(2.0, null, "metric"))
        assertEquals("", formatQuantity(null, "g", "metric"))
    }
}
