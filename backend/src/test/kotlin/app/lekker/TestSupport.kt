package app.lekker

import app.lekker.auth.HOUSEHOLD_HEADER
import app.lekker.auth.MeResponse
import app.lekker.core.AppConfig
import app.lekker.core.Db
import app.lekker.household.JoinedHousehold
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.cookies.HttpCookies
import io.ktor.client.plugins.defaultRequest
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.patch
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import kotlin.test.fail

val testConfig = AppConfig(
    port = 0,
    databaseUrl = System.getenv("TEST_DATABASE_URL") ?: "jdbc:postgresql://localhost:5432/lekker_test",
    databaseUser = System.getenv("TEST_DATABASE_USER") ?: "lekker",
    databasePassword = System.getenv("TEST_DATABASE_PASSWORD") ?: "lekker",
    dataDir = "build/test-data",
    secureCookies = false,
    openRegistration = false,
)

/** Empties every table so each test starts from nothing. */
fun resetDb() {
    Db.init(testConfig)
    Db.dataSource.connection.use { c ->
        val tables = c.createStatement().executeQuery(
            "SELECT tablename FROM pg_tables WHERE schemaname = 'public' AND tablename <> 'flyway_schema_history'"
        ).use { rs -> buildList { while (rs.next()) add(rs.getString(1)) } }
        if (tables.isNotEmpty()) {
            c.createStatement().execute("TRUNCATE ${tables.joinToString { "\"$it\"" }} RESTART IDENTITY CASCADE")
        }
    }
}

fun lekkerTest(block: suspend ApplicationTestBuilder.() -> Unit) = testApplication {
    resetDb()
    application { lekker(testConfig) }
    block()
}

/** Which household each test client sends in X-Household, like the app does. */
private val clientHouseholds = java.util.concurrent.ConcurrentHashMap<HttpClient, Long>()

/** Makes later calls from this client act in [householdId]. */
fun HttpClient.useHousehold(householdId: Long) { clientHouseholds[this] = householdId }

fun ApplicationTestBuilder.newClient(): HttpClient {
    lateinit var client: HttpClient
    client = createClient {
        install(ContentNegotiation) { json(json) }
        install(HttpCookies)
        defaultRequest { clientHouseholds[client]?.let { headers[HOUSEHOLD_HEADER] = it.toString() } }
    }
    return client
}

/** Signs up a user, creates a household and returns a client signed in as them. */
suspend fun ApplicationTestBuilder.signedIn(
    email: String = "joe@example.com",
    name: String = "Joe",
    household: String? = "Home",
    inviteCode: String? = null,
): HttpClient {
    val client = newClient()
    val me = client.postJson<MeResponse>(
        "/api/auth/register",
        mapOf("email" to email, "password" to "password123", "displayName" to name, "inviteCode" to inviteCode),
    )
    if (household != null && inviteCode == null) {
        client.useHousehold(client.postJson<JoinedHousehold>("/api/households", mapOf("name" to household)).householdId)
    } else {
        me.households.firstOrNull()?.let { client.useHousehold(it.id) }
    }
    return client
}

suspend fun HttpResponse.ensureOk(): HttpResponse {
    if (!status.isSuccess()) fail("${call.request.method.value} ${call.request.url} -> $status: ${bodyAsText()}")
    return this
}

/** Sends any map/list/primitive structure as JSON. */
fun HttpRequestBuilder.jsonBody(body: Any?) {
    setBody(io.ktor.http.content.TextContent(json.encodeToString(toJson(body)), ContentType.Application.Json))
}

suspend inline fun <reified T> HttpClient.getJson(path: String): T = get(path).ensureOk().body()
suspend inline fun <reified T> HttpClient.postJson(path: String, body: Any? = emptyMap<String, String>()): T =
    post(path) { jsonBody(body) }.ensureOk().body()
suspend inline fun <reified T> HttpClient.putJson(path: String, body: Any?): T =
    put(path) { jsonBody(body) }.ensureOk().body()
suspend inline fun <reified T> HttpClient.patchJson(path: String, body: Any?): T =
    patch(path) { jsonBody(body) }.ensureOk().body()
suspend fun HttpClient.deleteOk(path: String) { delete(path).ensureOk() }

/** A JSON object from mixed values, for request bodies. Maps and lists nest. */
fun obj(vararg pairs: Pair<String, Any?>): kotlinx.serialization.json.JsonObject =
    kotlinx.serialization.json.JsonObject(pairs.associate { (k, v) -> k to toJson(v) })

fun toJson(v: Any?): kotlinx.serialization.json.JsonElement = when (v) {
    null -> kotlinx.serialization.json.JsonNull
    is kotlinx.serialization.json.JsonElement -> v
    is Number -> kotlinx.serialization.json.JsonPrimitive(v)
    is Boolean -> kotlinx.serialization.json.JsonPrimitive(v)
    is String -> kotlinx.serialization.json.JsonPrimitive(v)
    is Map<*, *> -> kotlinx.serialization.json.JsonObject(v.entries.associate { it.key.toString() to toJson(it.value) })
    is Iterable<*> -> kotlinx.serialization.json.JsonArray(v.map { toJson(it) })
    else -> error("Can't turn ${v::class} into JSON")
}
