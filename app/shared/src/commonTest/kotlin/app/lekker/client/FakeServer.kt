package app.lekker.client

import app.lekker.auth.HouseholdSummary
import app.lekker.auth.MeResponse
import app.lekker.client.data.lekkerJson
import app.lekker.client.domain.Session
import com.russhwolf.settings.MapSettings
import com.russhwolf.settings.Settings
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.Dispatchers
import kotlinx.io.IOException
import org.koin.dsl.koinApplication
import org.koin.dsl.module

val home = HouseholdSummary(1, "Joe's home", "owner", "metric")
val joe = MeResponse(1, "joe@example.com", "Joe", currentHouseholdId = 1, households = listOf(home))

/** Just enough of Lekker's API to sign in to, at https://lekker.test. */
class FakeServer(settings: Settings = MapSettings()) {
    var me = joe
    var online = true

    /** The only session the server accepts. */
    var token = "secret"
    val requests = mutableListOf<String>()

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
            },
            dataModule(),
            viewModelModule(),
        )
    }
    val session: Session = app.koin.get()

    private fun MockRequestHandleScope.handle(request: HttpRequestData): HttpResponseData {
        if (!online) throw IOException("No connection")
        val path = request.url.encodedPath
        requests += "${request.method.value} $path"
        if (request.url.host != "lekker.test") return respond("<html>Someone's blog</html>", headers = headersOf(HttpHeaders.ContentType, "text/html"))
        return when (path) {
            "/api/auth/status" -> json("""{"registrationOpen":false}""")
            "/api/auth/login" -> json(
                lekkerJson.encodeToString(me),
                "lekker_session=$token; Max-Age=7776000; Path=/; Secure; HttpOnly; SameSite=Lax",
            )
            else -> when {
                request.headers[HttpHeaders.Cookie] != "lekker_session=$token" ->
                    json("""{"error":"Not signed in"}""", status = HttpStatusCode.Unauthorized)
                path == "/api/me" -> json(lekkerJson.encodeToString(me))
                path == "/api/auth/logout" -> respond("", HttpStatusCode.NoContent)
                else -> json("""{"error":"Not found"}""", status = HttpStatusCode.NotFound)
            }
        }
    }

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
