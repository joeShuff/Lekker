package app.lekker

import app.lekker.auth.NewApiToken
import app.lekker.plan.MealDto
import app.lekker.recipes.RecipeDetail
import app.lekker.shopping.ShoppingListSummary
import app.lekker.stock.LocationDto
import app.lekker.stock.StockItemDto
import io.ktor.client.HttpClient
import io.ktor.client.request.forms.formData
import io.ktor.client.request.forms.submitFormWithBinaryData
import io.ktor.client.request.get
import io.ktor.client.request.patch
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import io.ktor.http.contentType
import kotlin.test.Test
import kotlin.test.assertEquals

/** Anything a request can say that Lekker can't keep gets a 400 that says why, never a 500 or a wrong guess. */
class InputTest {
    /** Sends every [requests] entry and checks that all of them are refused, listing the ones that aren't. */
    private suspend fun HttpClient.refused(vararg requests: Triple<HttpMethod, String, Any?>) {
        val wrong = requests.mapNotNull { (method, path, body) ->
            val res = when (method) {
                HttpMethod.Get -> get(path)
                HttpMethod.Put -> put(path) { jsonBody(body) }
                HttpMethod.Patch -> patch(path) { jsonBody(body) }
                else -> post(path) { jsonBody(body) }
            }
            if (res.status == HttpStatusCode.BadRequest) null else "${method.value} $path ${body.toString().take(80)}: ${res.status}"
        }
        assertEquals(emptyList(), wrong)
    }

    private fun posted(path: String, body: Any?) = Triple(HttpMethod.Post, path, body)
    private fun patched(path: String, body: Any?) = Triple(HttpMethod.Patch, path, body)
    private fun got(path: String) = Triple(HttpMethod.Get, path, null)

    private suspend fun HttpClient.listId() = getJson<List<ShoppingListSummary>>("/api/shopping-lists").first().id
    private suspend fun HttpClient.place() = getJson<List<LocationDto>>("/api/storage").first().id

    @Test
    fun `every name and note has a sensible length`() = lekkerTest {
        val joe = signedIn()
        val name = "x".repeat(5_000)
        val note = "x".repeat(30_000)
        joe.refused(
            posted("/api/ingredients", mapOf("name" to name)),
            posted("/api/ingredients", mapOf("name" to "Egg", "pluralName" to name)),
            posted("/api/ingredients", mapOf("name" to "Egg", "notes" to note)),
            posted("/api/categories", mapOf("name" to name)),
            posted("/api/shops", mapOf("name" to name)),
            posted("/api/shopping-lists", mapOf("name" to name)),
            patched("/api/shopping-lists/${joe.listId()}", mapOf("name" to name)),
            posted("/api/storage", mapOf("name" to name)),
            posted("/api/loyalty-cards", mapOf("name" to name, "number" to "1")),
            posted("/api/loyalty-cards", mapOf("name" to "Tesco", "number" to "1", "note" to note)),
            Triple(HttpMethod.Put, "/api/use-soon/keep-times", mapOf("name" to name, "days" to 3)),
            Triple(HttpMethod.Put, "/api/rebuy/hidden", mapOf("name" to name, "hidden" to true)),
            Triple(HttpMethod.Post, "/api/rebuy/snooze", mapOf("name" to name, "days" to 3)),
            posted("/api/shopping-lists/${joe.listId()}/items", mapOf("name" to "Milk", "tags" to listOf(name))),
            posted("/api/shopping-lists/${joe.listId()}/items", mapOf("name" to "Milk", "tags" to List(1000) { "tag $it" })),
        )
    }

    @Test
    fun `numbers and lists have a sensible size`() = lekkerTest {
        val joe = signedIn()
        val items = "/api/shopping-lists/${joe.listId()}/items"
        val many = (1L..70_000L).toList()
        val meal = joe.postJson<MealDto>("/api/meal-plan", mapOf("date" to "2026-12-22", "title" to "Pie")).id
        joe.refused(
            posted(items, mapOf("name" to "Milk", "amount" to -1)),
            posted(items, mapOf("name" to "Milk", "mealIds" to many)),
            posted("/api/recipes", mapOf("name" to "Pie", "prepMinutes" to Int.MAX_VALUE, "cookMinutes" to 1)),
            posted("/api/recipes", mapOf("name" to "Pie", "steps" to listOf(mapOf("text" to "Bake", "minutes" to -5)))),
            posted("/api/recipes", mapOf("name" to "Pie", "photoIds" to many)),
            patched("/api/meal-plan/$meal", mapOf("photoIds" to many)),
        )
        val pie = joe.postJson<RecipeDetail>("/api/recipes", mapOf("name" to "Gin", "prepMinutes" to 20, "cookMinutes" to 90 * 24 * 60 / 2))
        assertEquals(64_820, pie.totalMinutes)
    }

    @Test
    fun `dates are ones the calendar can hold`() = lekkerTest {
        val joe = signedIn()
        val far = "%2B999999999-01-01"
        joe.refused(
            posted("/api/meal-plan", mapOf("date" to "+999999999-01-01", "title" to "Pie")),
            posted("/api/stock", mapOf("locationId" to joe.place(), "name" to "Pie", "addedAt" to "+999999999-01-01")),
            posted("/api/stock", mapOf("locationId" to joe.place(), "name" to "Pie", "addedAt" to "+900000000-01-01T00:00:00Z")),
            got("/api/meal-plan?from=$far&to=$far"),
            got("/api/meal-plan/ingredients?from=$far&to=$far"),
            got("/api/meal-plan/ingredients?from=2026-01-01&to=2036-01-01"),
        )
    }

    @Test
    fun `text that can't be stored is refused wherever it's sent`() = lekkerTest {
        val joe = signedIn()
        val bad = "a\u0000b"
        joe.refused(
            posted("/api/auth/login", mapOf("email" to bad, "password" to "password123")),
            posted("/api/recipes", mapOf("name" to bad)),
            posted("/api/shopping-lists/${joe.listId()}/items", mapOf("name" to bad)),
            posted("/api/shops", mapOf("name" to bad)),
            got("/api/shared/a%00b"),
        )
    }

    @Test
    fun `an unreadable request isn't taken for an empty one`() = lekkerTest {
        val joe = signedIn()
        val peas = joe.postJson<StockItemDto>("/api/stock", mapOf("locationId" to joe.place(), "name" to "Peas", "quantity" to 5))
        val meal = joe.postJson<MealDto>("/api/meal-plan", mapOf("date" to "2026-12-22", "title" to "Pie")).id
        joe.refused(
            posted("/api/stock/${peas.id}/use", mapOf("quantity" to "lots")),
            posted("/api/meal-plan/$meal/done", mapOf("done" to "maybe")),
            got("/api/shopping-lists/${joe.listId()}?shopId=tesco"),
            got("/api/stock?locationId=freezer"),
        )
        assertEquals(5.0, joe.getJson<List<StockItemDto>>("/api/stock").single().quantity)
        // With nothing sent at all, one is used.
        assertEquals(HttpStatusCode.NoContent, joe.post("/api/stock/${peas.id}/use").status)
        assertEquals(4.0, joe.getJson<List<StockItemDto>>("/api/stock").single().quantity)
    }

    @Test
    fun `signing up needs something like an email address`() = lekkerTest {
        for (email in listOf("@", "joe@", "@example.com", "joe smith@example.com", "joe@example.com\nx")) {
            val res = newClient().post("/api/auth/register") { jsonBody(mapOf("email" to email, "password" to "password123", "displayName" to "Joe")) }
            assertEquals(HttpStatusCode.BadRequest, res.status, email)
        }
    }

    @Test
    fun `an import form's text is kept short, whatever size its files can be`() = lekkerTest {
        val joe = signedIn()
        suspend fun send(fields: Map<String, String>) =
            joe.submitFormWithBinaryData("/api/import/website/link", formData { fields.forEach { (k, v) -> append(k, v) } })
        val long = send(mapOf("url" to "https://example.com/" + "x".repeat(3_000_000)))
        assertEquals(HttpStatusCode.BadRequest, long.status, long.bodyAsText())
        assertEquals("{\"error\":\"That's more text than an import needs\"}", long.bodyAsText())
        assertEquals(HttpStatusCode.BadRequest, send(List(2_000) { "field$it" to "x" }.toMap()).status)
        val notAForm = joe.post("/api/import/website/link") { contentType(ContentType.Application.Json); setBody("{}") }
        assertEquals(HttpStatusCode.BadRequest, notAForm.status)
        for (body in listOf("", "nothing like a form")) {
            val broken = joe.post("/api/import/website/link") { setBody(TextContent(body, ContentType.MultiPart.FormData.withParameter("boundary", "x"))) }
            assertEquals(HttpStatusCode.BadRequest, broken.status, body)
        }
    }

    @Test
    fun `an assistant's numbers don't wrap round`() = lekkerTest {
        val joe = signedIn()
        val key = joe.postJson<NewApiToken>("/api/tokens", mapOf("name" to "Test")).token
        val res = joe.post("/api/mcp") {
            headers.append("Authorization", "Bearer $key")
            jsonBody(mapOf(
                "jsonrpc" to "2.0", "id" to 1, "method" to "tools/call",
                "params" to mapOf("name" to "plan_meal", "arguments" to mapOf("date" to "2026-12-22", "title" to "Pie", "servings" to 4_294_967_298L)),
            ))
        }
        assertEquals(true, "\"isError\":true" in res.bodyAsText(), res.bodyAsText())
    }
}
