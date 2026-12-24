package app.lekker.client.units.domain

import kotlin.test.Test
import kotlin.test.assertEquals

/** The same cases as the web app's units.test.ts. */
class QuantityTest {
    @Test
    fun leavesMetricAloneInAMetricHousehold() {
        assertEquals("500g", formatQuantity(500.0, "g", "metric"))
        assertEquals("1500g", formatQuantity(1500.0, "g", "metric"))
        assertEquals("1.5kg", formatQuantity(1.5, "kg", "metric"))
    }

    @Test
    fun convertsBetweenSystems() {
        assertEquals("454g", formatQuantity(1.0, "lb", "metric"))
        assertEquals("480ml", formatQuantity(2.0, "cup", "metric"))
        assertEquals("1.2l", formatQuantity(5.0, "cup", "metric"))
        assertEquals("3.53 oz", formatQuantity(100.0, "g", "imperial"))
        assertEquals("1.1 lb", formatQuantity(500.0, "g", "imperial"))
    }

    @Test
    fun keepsSpoonsAndCountsWithFractions() {
        assertEquals("½ tsp", formatQuantity(0.5, "tsp", "imperial"))
        assertEquals("3 cloves", formatQuantity(3.0, "clove", "metric"))
        assertEquals("1 clove", formatQuantity(1.0, "clove", "metric"))
        assertEquals("1½", formatQuantity(1.5, "pc", "metric"))
        assertEquals("2", formatQuantity(2.0, null, "metric"))
        assertEquals("", formatQuantity(null, "g", "metric"))
    }

    @Test
    fun scales() {
        assertEquals("300g", formatQuantity(200.0, "g", "metric", scale = 1.5))
        assertEquals("½ tbsp", formatQuantity(1.0, "tbsp", "metric", scale = 0.5))
    }

    @Test
    fun formatsNumbers() {
        assertEquals("⅓", formatNumber(0.333, true))
        assertEquals("2¼", formatNumber(2.25, true))
        assertEquals("12.3", formatNumber(12.345, false))
        assertEquals("0", formatNumber(0.0, true))
    }
}
