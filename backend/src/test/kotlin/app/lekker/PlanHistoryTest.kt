package app.lekker

import app.lekker.auth.MeResponse
import app.lekker.core.db
import app.lekker.core.now
import app.lekker.plan.MealDto
import app.lekker.plan.MealEventDto
import app.lekker.plan.MealEvents
import app.lekker.shopping.ItemChange
import app.lekker.shopping.UndoneEvent
import app.lekker.stock.LocationDto
import app.lekker.stock.StockItemDto
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.http.HttpStatusCode
import org.jetbrains.exposed.v1.jdbc.update
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PlanHistoryTest {
    private suspend fun HttpClient.plan() = getJson<List<MealDto>>("/api/meal-plan?from=2026-12-20&to=2026-12-31")
    private suspend fun HttpClient.changes() = getJson<List<MealEventDto>>("/api/meal-plan/changes")
    private suspend fun HttpClient.undo(id: Long) = post("/api/meal-plan/changes/$id/undo")
    private suspend fun HttpClient.meal(vararg fields: Pair<String, Any?>) = postJson<MealDto>("/api/meal-plan", obj(*fields))

    /** Undoes the latest change, which adds one line saying what it undid. */
    private suspend fun HttpClient.undoLatest() {
        val before = changes()
        assertTrue(before.first().canUndo)
        undo(before.first().id).ensureOk()
        val after = changes()
        assertEquals(before.map { it.id }, after.drop(1).map { it.id })
        assertEquals(before.first().run { UndoneEvent(id, kind, at) }, after.first().details.undoes)
    }

    @Test
    fun `the plan remembers who changed what, and can undo it`() = lekkerTest {
        val joe = signedIn()
        val pie = joe.meal("date" to "2026-12-21", "title" to "Pie", "servings" to 2)
        val planned = joe.changes().single()
        assertEquals(listOf("added", "Pie", "Joe", "2026-12-21"), listOf(planned.kind, planned.title, planned.by, planned.details.date))

        joe.patchJson<MealDto>("/api/meal-plan/${pie.id}", obj("date" to "2026-12-23", "slot" to "lunch", "servings" to 4, "note" to "Use the big dish"))
        val edited = joe.plan()
        assertEquals(
            listOf(ItemChange("date", "2026-12-21", "2026-12-23"), ItemChange("slot", "dinner", "lunch"), ItemChange("servings", "2", "4"), ItemChange("note", null, "Use the big dish")),
            joe.changes().first().details.changes,
        )
        // Saving without changing anything isn't worth a line.
        joe.patchJson<MealDto>("/api/meal-plan/${pie.id}", obj("servings" to 4))
        assertEquals(2, joe.changes().size)
        joe.undoLatest()
        assertEquals(listOf(pie), joe.plan())
        // Undoing the undo does it again.
        joe.undoLatest()
        assertEquals(edited, joe.plan())

        // Changed since, so the earlier change can't be undone, but another field can.
        joe.patchJson<MealDto>("/api/meal-plan/${pie.id}", obj("comment" to "Lovely"))
        joe.patchJson<MealDto>("/api/meal-plan/${pie.id}", obj("note" to ""))
        assertEquals(listOf(true, true, false), joe.changes().take(3).map { it.canUndo })
        // Planning it can't be undone once it has a comment.
        assertFalse(joe.changes().last().canUndo)
        assertEquals(HttpStatusCode.Conflict, joe.undo(planned.id).status)

        // Removed: it comes back as it was, and only once.
        val whole = joe.plan()
        joe.deleteOk("/api/meal-plan/${pie.id}")
        val removed = joe.changes().first()
        joe.undoLatest()
        assertEquals(whole, joe.plan())
        assertEquals(HttpStatusCode.Conflict, joe.undo(removed.id).status)
        assertEquals(joe.changes().map { it.id }, joe.getJson<List<MealEventDto>>("/api/meal-plan/${pie.id}/changes").map { it.id })

        // Another household has its own, and can't touch this one.
        val event = joe.changes().first().id
        joe.postJson<MeResponse>("/api/households", mapOf("name" to "Elsewhere"))
        assertEquals(emptyList(), joe.changes())
        assertEquals(HttpStatusCode.NotFound, joe.undo(event).status)
        assertEquals(HttpStatusCode.NotFound, joe.get("/api/meal-plan/${pie.id}/changes").status)
    }

    @Test
    fun `a swap is one line and is undone whole`() = lekkerTest {
        val joe = signedIn()
        val pie = joe.meal("date" to "2026-12-21", "title" to "Pie")
        val curry = joe.meal("date" to "2026-12-22", "title" to "Curry")
        val before = joe.plan()
        joe.postJson<MealDto>("/api/meal-plan/${pie.id}/move", obj("date" to "2026-12-22", "swap" to true))
        val swapped = joe.plan()
        val event = joe.changes().first()
        assertEquals(3, joe.changes().size)
        assertEquals("Pie" to listOf("Curry"), event.title to event.details.swappedWith)
        assertEquals(listOf(ItemChange("date", "2026-12-21", "2026-12-22")), event.details.changes)
        // The other meal knows about it too.
        assertEquals(listOf("Pie"), joe.getJson<List<MealEventDto>>("/api/meal-plan/${curry.id}/changes").first().details.swappedWith)

        joe.undoLatest()
        assertEquals(before, joe.plan())
        joe.undoLatest()
        assertEquals(swapped, joe.plan())

        // Not once the other meal has moved on.
        joe.postJson<MealDto>("/api/meal-plan/${curry.id}/move", obj("date" to "2026-12-28"))
        assertEquals(listOf(true, false), joe.changes().take(2).map { it.canUndo })
        assertEquals(HttpStatusCode.Conflict, joe.undo(joe.changes()[1].id).status)
    }

    @Test
    fun `undoing eating a freezer meal puts the portions back`() = lekkerTest {
        val joe = signedIn()
        val freezer = joe.getJson<List<LocationDto>>("/api/storage").first()
        suspend fun stock() = joe.getJson<List<StockItemDto>>("/api/stock")
        val batch = joe.postJson<StockItemDto>("/api/stock", obj("locationId" to freezer.id, "name" to "Chilli", "quantity" to 3))
        val meal = joe.meal("date" to "2026-12-24", "stockItemId" to batch.id, "servings" to 2)
        suspend fun done(done: Boolean) = joe.postJson<MealDto>("/api/meal-plan/${meal.id}/done", obj("done" to done))

        done(true)
        done(true)
        assertEquals(listOf("eaten", "added"), joe.changes().map { it.kind })
        assertEquals(1.0, stock().single().quantity)
        joe.undoLatest()
        assertEquals(3.0, stock().single().quantity)
        assertFalse(joe.plan().single().done)
        joe.undoLatest()
        assertEquals(1.0, stock().single().quantity)

        // Saying it wasn't eaten leaves the freezer alone, and so does undoing that.
        done(false)
        assertEquals(1.0, stock().single().quantity)
        joe.undoLatest()
        assertEquals(1.0, stock().single().quantity)

        // The last of a batch: the batch comes back.
        done(false)
        done(true)
        assertEquals(emptyList(), stock())
        joe.undoLatest()
        assertEquals(batch.copy(quantity = 1.0), stock().single())
        assertFalse(joe.plan().single().stockGone)
    }

    @Test
    fun `several meals planned at once each have a line`() = lekkerTest {
        val joe = signedIn()
        joe.postJson<List<MealDto>>("/api/meal-plan/bulk", obj("meals" to listOf(mapOf("date" to "2026-12-21", "title" to "Pie"), mapOf("date" to "2026-12-22", "title" to "Curry"))))
        assertEquals(listOf("Curry", "Pie"), joe.changes().map { it.title })
        joe.undoLatest()
        assertEquals(listOf("Pie"), joe.plan().map { it.title })
        // Old events stay in the database only.
        db { MealEvents.update { it[at] = now().minusDays(15) } }
        assertEquals(emptyList(), joe.changes())
    }
}
