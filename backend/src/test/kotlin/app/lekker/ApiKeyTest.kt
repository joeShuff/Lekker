package app.lekker

import app.lekker.auth.NewApiToken
import app.lekker.household.HouseholdDetail
import app.lekker.plan.MealDto
import app.lekker.shopping.Purchases
import app.lekker.shopping.ShopCheckoffs
import app.lekker.shopping.ShopDto
import app.lekker.shopping.ShoppingItemDto
import app.lekker.shopping.ShoppingListDetail
import app.lekker.shopping.ShoppingListSummary
import app.lekker.auth.MeResponse
import io.ktor.client.HttpClient
import io.ktor.client.plugins.defaultRequest
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.patch
import io.ktor.client.request.post
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.HttpStatusCode
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.utils.io.readLine
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeout
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

/** API keys on the ordinary API, which is how Home Assistant signs in. */
class ApiKeyTest {
    private fun ApplicationTestBuilder.withKey(key: String): HttpClient =
        newClient().config { defaultRequest { header("Authorization", "Bearer $key") } }

    private suspend fun HttpClient.newKey() = postJson<NewApiToken>("/api/tokens", mapOf("name" to "Home Assistant")).token

    @Test
    fun `a key works in the household it was made in, whichever one its user is in now`() = lekkerTest {
        val joe = signedIn()
        val ha = withKey(joe.newKey())
        joe.postJson<MeResponse>("/api/households", mapOf("name" to "Holiday cottage"))

        assertEquals("Home", ha.getJson<HouseholdDetail>("/api/household").name)
        ha.postJson<MealDto>("/api/meal-plan", obj("date" to "2026-12-22", "title" to "Pizza"))
        assertEquals("Pizza", ha.getJson<List<MealDto>>("/api/meal-plan?from=2026-12-22&to=2026-12-22").single().title)
        assertEquals(emptyList(), joe.getJson<List<MealDto>>("/api/meal-plan?from=2026-12-22&to=2026-12-22"))
    }

    @Test
    fun `a key can't make keys, change the household or manage members`() = lekkerTest {
        val joe = signedIn()
        val ha = withKey(joe.newKey())
        val statuses = listOf(
            ha.get("/api/tokens"),
            ha.post("/api/tokens") { jsonBody(mapOf("name" to "Sneaky")) },
            ha.delete("/api/tokens/1"),
            ha.post("/api/household/invites"),
            ha.delete("/api/household/members/1"),
            ha.patch("/api/household") { jsonBody(mapOf("name" to "Mine now")) },
            ha.post("/api/households") { jsonBody(mapOf("name" to "Another")) },
            ha.get("/api/me"),
        ).map { it.status }
        assertEquals(List(statuses.size) { HttpStatusCode.Unauthorized }, statuses)
    }

    @Test
    fun `a wrong or removed key is turned away, but a proxy's own login doesn't get in the way`() = lekkerTest {
        val joe = signedIn()
        val key = joe.postJson<NewApiToken>("/api/tokens", mapOf("name" to "Home Assistant"))
        assertEquals(HttpStatusCode.Unauthorized, withKey("lk_nope").get("/api/household").status)
        joe.deleteOk("/api/tokens/${key.id}")
        assertEquals(HttpStatusCode.Unauthorized, withKey(key.token).get("/api/household").status)

        assertEquals(HttpStatusCode.OK, joe.get("/api/household") { header("Authorization", "Basic am9lOmpvZQ==") }.status)
    }

    @Test
    fun `a key can listen for changes`() = lekkerTest {
        val joe = signedIn()
        val ha = withKey(joe.newKey())
        coroutineScope {
            ha.prepareGet("/api/events").execute { res ->
                assertEquals(HttpStatusCode.OK, res.status)
                val lines = res.bodyAsChannel()
                // The first ping means we're subscribed or about to be, so keep changing things until one arrives.
                val change = async {
                    var line: String? = lines.readLine()
                    while (line != null && !line.startsWith("data:")) line = lines.readLine()
                    line
                }
                withTimeout(10_000) {
                    while (!change.isCompleted) {
                        joe.postJson<MealDto>("/api/meal-plan", obj("date" to "2026-12-22", "title" to "Pizza"))
                        kotlinx.coroutines.delay(100)
                    }
                }
                assertEquals(true, assertNotNull(change.await()).contains("\"plan\""))
            }
        }
    }

    @Test
    fun `a tick can skip teaching the shop's order`() = lekkerTest {
        val joe = signedIn()
        val list = joe.getJson<List<ShoppingListSummary>>("/api/shopping-lists").first()
        val shop = joe.postJson<List<ShopDto>>("/api/shops", mapOf("name" to "Lidl")).first { it.name == "Lidl" }
        joe.patchJson<ShoppingListDetail>("/api/shopping-lists/${list.id}", obj("name" to list.name, "shopId" to shop.id))
        fun learned() = transaction { ShopCheckoffs.selectAll().count() }

        val milk = joe.postJson<ShoppingItemDto>("/api/shopping-lists/${list.id}/items", mapOf("text" to "2 l milk"))
        assertNotNull(joe.postJson<ShoppingItemDto>("/api/shopping-items/${milk.id}/check", obj("learnOrder" to false)).checkedAt)
        assertEquals(0, learned())
        // It still counts as bought, just not at the list's usual shop.
        assertEquals(listOf<Long?>(null), transaction { Purchases.selectAll().map { it[Purchases.shopId] } })

        val eggs = joe.postJson<ShoppingItemDto>("/api/shopping-lists/${list.id}/items", mapOf("text" to "eggs"))
        joe.postJson<ShoppingItemDto>("/api/shopping-items/${eggs.id}/check")
        assertEquals(1, learned())
    }
}
