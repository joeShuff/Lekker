package app.lekker

import app.lekker.recipes.RecipeDetail
import app.lekker.stock.LocationDto
import app.lekker.stock.StockEventDto
import app.lekker.stock.StockItemDto
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class StockTest {
    @Test
    fun `freeze portions of a recipe and eat them`() = lekkerTest {
        val joe = signedIn()
        val freezer = joe.getJson<List<LocationDto>>("/api/storage").first { it.kind == "freezer" }
        val recipe = joe.postJson<RecipeDetail>("/api/recipes", bolognese())
        val batch = joe.postJson<StockItemDto>("/api/stock", obj(
            "locationId" to freezer.id, "recipeId" to recipe.id, "quantity" to 2, "addedAt" to "2026-12-03",
        ))
        assertEquals("Spaghetti bolognese", batch.name)
        assertTrue(batch.addedAt.startsWith("2026-12-03"))
        assertEquals("Joe", batch.addedBy)
        assertEquals(2.0, joe.getJson<List<LocationDto>>("/api/storage").first { it.id == freezer.id }.portions)

        joe.postJson<Unit>("/api/stock/${batch.id}/use")
        assertEquals(1.0, joe.getJson<List<StockItemDto>>("/api/stock?recipeId=${recipe.id}").single().quantity)
        joe.postJson<Unit>("/api/stock/${batch.id}/use")
        assertEquals(0, joe.getJson<List<StockItemDto>>("/api/stock").size)

        val history = joe.getJson<List<StockEventDto>>("/api/stock/history")
        assertEquals(listOf("used", "used", "added"), history.map { it.kind })
    }

    @Test
    fun `free text stock, move and discard`() = lekkerTest {
        val joe = signedIn()
        val (freezer, fridge) = joe.getJson<List<LocationDto>>("/api/storage")
        val peas = joe.postJson<StockItemDto>("/api/stock", obj("locationId" to fridge.id, "name" to "Peas", "quantity" to 500, "unit" to "g"))
        val moved = joe.patchJson<StockItemDto>("/api/stock/${peas.id}", obj("locationId" to freezer.id, "note" to "garden peas"))
        assertEquals("Freezer", moved.locationName)
        assertEquals("garden peas", moved.note)
        joe.deleteOk("/api/stock/${peas.id}")
        assertEquals(listOf("discarded", "moved", "added"), joe.getJson<List<StockEventDto>>("/api/stock/history").map { it.kind })
    }

    @Test
    fun `custom storage places`() = lekkerTest {
        val joe = signedIn()
        val list = joe.postJson<List<LocationDto>>("/api/storage", obj("name" to "Garage freezer", "kind" to "freezer"))
        assertEquals(4, list.size)
        assertEquals("Garage freezer", list.last().name)
    }
}
