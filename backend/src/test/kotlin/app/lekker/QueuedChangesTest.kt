package app.lekker

import app.lekker.auth.MeResponse
import app.lekker.household.Invite
import app.lekker.shopping.ShoppingItemDto
import app.lekker.shopping.ShoppingListDetail
import app.lekker.shopping.ShoppingListSummary
import app.lekker.stock.LocationDto
import app.lekker.stock.StockItemDto
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import java.time.Duration
import java.time.Instant
import java.time.OffsetDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class QueuedChangesTest {
    private suspend fun HttpClient.change(id: String, path: String, body: Any? = emptyMap<String, String>(), ageMs: Long? = null, household: Long? = null): HttpResponse =
        post(path) {
            header("Idempotency-Key", id)
            ageMs?.let { header("Lekker-Change-Age", it) }
            household?.let { header("Lekker-Household", it) }
            jsonBody(body)
        }

    private suspend fun HttpClient.listId() = getJson<List<ShoppingListSummary>>("/api/shopping-lists").first().id
    private suspend fun HttpClient.list() = getJson<ShoppingListDetail>("/api/shopping-lists/${listId()}")

    @Test
    fun `a change sent twice is applied once and gets the same answer`() = lekkerTest {
        val joe = signedIn()
        val path = "/api/shopping-lists/${joe.listId()}/items"
        val first = joe.change("change-0001", path, mapOf("text" to "2 l milk"))
        val again = joe.change("change-0001", path, mapOf("text" to "2 l milk"))
        assertEquals(HttpStatusCode.Created, again.status)
        assertEquals(first.bodyAsText(), again.bodyAsText())
        assertEquals(2.0, joe.list().items.single().amount)

        // An answer without a body is repeated too.
        val freezer = joe.getJson<List<LocationDto>>("/api/storage").first()
        val curry = joe.postJson<StockItemDto>("/api/stock", mapOf("locationId" to freezer.id, "name" to "Curry", "quantity" to 3))
        repeat(2) { assertEquals(HttpStatusCode.NoContent, joe.change("change-0002", "/api/stock/${curry.id}/use").status) }
        assertEquals(2.0, joe.getJson<List<StockItemDto>>("/api/stock").single().quantity)
    }

    @Test
    fun `the same change sent several times at once is applied once`() = lekkerTest {
        val joe = signedIn()
        val path = "/api/shopping-lists/${joe.listId()}/items"
        val statuses = coroutineScope { List(6) { async { joe.change("change-0001", path, mapOf("text" to "1 l milk")).status } }.awaitAll() }
        assertTrue(statuses.all { it == HttpStatusCode.Created || it == HttpStatusCode.ServiceUnavailable }, "$statuses")
        assertEquals(1.0, joe.list().items.single().amount)
    }

    @Test
    fun `a change that failed can be tried again`() = lekkerTest {
        val joe = signedIn()
        val path = "/api/shopping-lists/${joe.listId()}/items"
        assertEquals(HttpStatusCode.BadRequest, joe.change("change-0001", path).status)
        assertEquals(HttpStatusCode.Created, joe.change("change-0001", path, mapOf("text" to "milk")).status)
    }

    @Test
    fun `two people's ids don't get mixed up`() = lekkerTest {
        val joe = signedIn()
        val invite = joe.postJson<Invite>("/api/household/invites")
        val sam = signedIn("sam@example.com", "Sam", inviteCode = invite.code)
        val path = "/api/shopping-lists/${joe.listId()}/items"
        joe.change("change-0001", path, mapOf("text" to "milk")).ensureOk()
        sam.change("change-0001", path, mapOf("text" to "eggs")).ensureOk()
        assertEquals(setOf("milk", "eggs"), joe.list().items.map { it.name.lowercase() }.toSet())
    }

    @Test
    fun `a late change is recorded at the time it was made`() = lekkerTest {
        val joe = signedIn()
        val milk = joe.postJson<ShoppingItemDto>("/api/shopping-lists/${joe.listId()}/items", mapOf("text" to "milk"))
        val ticked: ShoppingItemDto = joe.change("change-0001", "/api/shopping-items/${milk.id}/check", ageMs = 3_600_000).ensureOk().body()
        val age = Duration.between(OffsetDateTime.parse(ticked.checkedAt!!).toInstant(), Instant.now())
        assertTrue(age.toMinutes() in 59..61, "ticked $age ago")

        // Only that request: the next one is back on the real clock.
        val eggs = joe.postJson<ShoppingItemDto>("/api/shopping-lists/${joe.listId()}/items", mapOf("text" to "eggs"))
        assertTrue(Duration.between(OffsetDateTime.parse(eggs.createdAt).toInstant(), Instant.now()).toMinutes() < 1)
    }

    @Test
    fun `a change for another household is turned away`() = lekkerTest {
        val joe = signedIn()
        val home = joe.getJson<MeResponse>("/api/me").currentHouseholdId!!
        val path = "/api/shopping-lists/${joe.listId()}/items"
        assertEquals(HttpStatusCode.PreconditionFailed, joe.change("change-0001", path, mapOf("text" to "milk"), household = home + 1).status)
        assertEquals(HttpStatusCode.Created, joe.change("change-0001", path, mapOf("text" to "milk"), household = home).status)
    }

    @Test
    fun `it needs a signed-in user`() = lekkerTest {
        signedIn()
        assertEquals(HttpStatusCode.Unauthorized, newClient().change("change-0001", "/api/shopping-lists/1/items", mapOf("text" to "milk"), ageMs = 1000).status)
    }
}
