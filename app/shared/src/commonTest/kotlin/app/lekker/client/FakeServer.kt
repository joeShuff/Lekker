package app.lekker.client

import app.lekker.auth.HouseholdSummary
import app.lekker.auth.MeResponse
import app.lekker.client.data.lekkerJson
import app.lekker.client.domain.Session
import app.lekker.client.offline.data.SavedFiles
import app.lekker.client.timers.domain.Alarms
import app.lekker.client.timers.domain.NoAlarms
import app.lekker.shopping.AddedItems
import app.lekker.shopping.BulkItems
import app.lekker.shopping.ShopDto
import app.lekker.shopping.ShoppingItemDto
import app.lekker.shopping.ShoppingItemPatch
import app.lekker.shopping.ShoppingListDetail
import app.lekker.shopping.ShoppingListSummary
import app.lekker.shopping.Suggestion
import com.russhwolf.settings.MapSettings
import com.russhwolf.settings.Settings
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import io.ktor.http.headersOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.io.IOException
import org.koin.dsl.koinApplication
import org.koin.dsl.module

val home = HouseholdSummary(1, "Joe's home", "owner", "metric")
val joe = MeResponse(1, "joe@example.com", "Joe", currentHouseholdId = 1, households = listOf(home))

fun shoppingItem(id: Long, name: String) = ShoppingItemDto(id, listId = 1, name = name, createdAt = "2026-12-22T09:00:00Z")

/** Just enough of Lekker's API to sign in to and shop with, at https://lekker.test. Tests add any other [answers]. */
class FakeServer(settings: Settings = MapSettings(), files: SavedFiles = SavedFiles()) {
    var me = joe
    var online = true

    /** The only session the server accepts. */
    var token = "secret"

    // Tests of the whole screen look at this from another thread.
    private val log = MutableStateFlow(emptyList<String>())
    val requests: List<String> get() = log.value

    /** The id of every change that was sent, whether or not it got through. */
    val changeIds: List<String> get() = ids.value
    private val ids = MutableStateFlow(emptyList<String>())

    /** The app's own set-up, talking to this server. */
    val app = koinApplication {
        modules(
            module {
                single<Settings> { settings }
                single<HttpClientEngine> {
                    MockEngine.create {
                        // On the caller's own thread, so nothing of a finished test is still running when the next one replaces the main thread.
                        dispatcher = Dispatchers.Unconfined
                        addHandler { request -> handle(request) }
                    }
                }
                single<Alarms> { NoAlarms }
                single { files }
            },
            dataModule(),
            domainModule(),
            viewModelModule(),
        )
    }
    val session: Session = app.koin.get()

    /** What else it answers, as JSON by request, like "GET /api/stock". One with a query only answers that query. */
    val answers = mutableMapOf<String, String>()

    internal inline fun <reified T> answer(request: String, value: T) {
        answers[request] = lekkerJson.encodeToString(value)
    }

    /** The bodies of the requests in [answers], by request. */
    val bodies = mutableMapOf<String, String>()

    var items = listOf<ShoppingItemDto>()
    var bought = listOf<ShoppingItemDto>()

    /** Turns down every change to the shopping list. */
    var refusing = false

    private suspend fun MockRequestHandleScope.handle(request: HttpRequestData): HttpResponseData {
        request.headers["Idempotency-Key"]?.let { id -> ids.update { it + id } }
        if (!online) throw IOException("No connection")
        val path = request.url.encodedPath
        log.update { it + "${request.method.value} $path" }
        if (request.url.host != "lekker.test") return respond("<html>Someone's blog</html>", headers = headersOf(HttpHeaders.ContentType, "text/html"))
        val answer = answers["${request.method.value} ${request.url.encodedPathAndQuery}"] ?: answers["${request.method.value} $path"]
        return when (path) {
            "/api/auth/status" -> json("""{"registrationOpen":false}""")
            "/api/auth/login" -> json(lekkerJson.encodeToString(me), cookie())
            else -> when {
                request.headers[HttpHeaders.Cookie] != "lekker_session=$token" ->
                    json("""{"error":"Not signed in"}""", status = HttpStatusCode.Unauthorized)
                answer != null -> {
                    (request.body as? TextContent)?.let { bodies["${request.method.value} $path"] = it.text }
                    json(answer)
                }
                path == "/api/auth/password" -> changePassword((request.body as TextContent).text)
                path == "/api/me" -> json(lekkerJson.encodeToString(me))
                path == "/api/auth/logout" -> respond("", HttpStatusCode.NoContent)
                path.startsWith("/api/sho") -> shopping(request, path)
                path == "/api/categories" -> json("[]")
                else -> notFound()
            }
        }
    }

    /** Ends the session and starts another. */
    private fun MockRequestHandleScope.changePassword(body: String): HttpResponseData {
        if ("\"currentPassword\":\"password123\"" !in body) {
            return json("""{"error":"That's not your current password"}""", status = HttpStatusCode.Forbidden)
        }
        bodies["POST /api/auth/password"] = body
        token = "new"
        return respond("", HttpStatusCode.NoContent, headersOf(HttpHeaders.SetCookie, cookie()))
    }

    private fun cookie() = "lekker_session=$token; Max-Age=7776000; Path=/; Secure; HttpOnly; SameSite=Lax"

    private suspend fun MockRequestHandleScope.shopping(request: HttpRequestData, path: String): HttpResponseData {
        if (refusing && request.method != HttpMethod.Get) return json("""{"error":"Not today"}""", status = HttpStatusCode.BadRequest)
        val id = path.split("/").firstNotNullOfOrNull { it.toLongOrNull() }
        val item = (items + bought).find { it.id == id }
        fun body() = (request.body as TextContent).text
        return when {
            path == "/api/shops" -> json(lekkerJson.encodeToString(listOf(ShopDto(1, "Lidl"))))
            path == "/api/shopping-suggestions" -> json(lekkerJson.encodeToString(listOf(Suggestion("Bananas", score = 2.0))))
            path == "/api/shopping-lists" -> json(lekkerJson.encodeToString(listOf(ShoppingListSummary(1, "Shopping", uncheckedCount = items.size))))
            path == "/api/shopping-lists/1" -> json(lekkerJson.encodeToString(ShoppingListDetail(1, "Shopping", items = items, recent = bought)))
            path == "/api/shopping-lists/1/items/bulk" -> {
                val input = lekkerJson.decodeFromString<BulkItems>(body()).items.single()
                val new = shoppingItem((items + bought).maxOfOrNull { it.id }?.plus(1) ?: 1, input.name ?: input.text!!)
                items = items + new
                json(lekkerJson.encodeToString(AddedItems(listOf(new))))
            }
            item == null -> notFound()
            path.endsWith("/check") -> {
                items = items - item
                bought = listOf(item) + bought
                json(lekkerJson.encodeToString(item))
            }
            path.endsWith("/uncheck") -> {
                bought = bought - item
                items = items + item
                json(lekkerJson.encodeToString(item))
            }
            request.method == HttpMethod.Delete -> {
                items = items - item
                respond("", HttpStatusCode.NoContent)
            }
            request.method == HttpMethod.Patch -> {
                val patch = lekkerJson.decodeFromString<ShoppingItemPatch>(body())
                val new = item.copy(name = patch.name ?: item.name, checkIfNeeded = patch.checkIfNeeded ?: item.checkIfNeeded)
                items = items.map { if (it.id == item.id) new else it }
                json(lekkerJson.encodeToString(new))
            }
            else -> notFound()
        }
    }

    private fun MockRequestHandleScope.notFound() = json("""{"error":"Not found"}""", status = HttpStatusCode.NotFound)

    private fun MockRequestHandleScope.json(body: String, cookie: String? = null, status: HttpStatusCode = HttpStatusCode.OK) =
        respond(
            body,
            status,
            headersOf(
                HttpHeaders.ContentType to listOf("application/json"),
                HttpHeaders.SetCookie to listOfNotNull(cookie),
            ),
        )
}
