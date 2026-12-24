package app.lekker

import app.lekker.core.Db
import app.lekker.core.now
import app.lekker.imports.ImportField
import app.lekker.imports.ImportKind
import app.lekker.imports.ImportRunDto
import app.lekker.imports.Outcome
import app.lekker.imports.RunStatus
import app.lekker.imports.providers.bring.BringClient
import app.lekker.shopping.ItemEventDto
import app.lekker.shopping.ShoppingItemDto
import app.lekker.shopping.ShoppingListDetail
import app.lekker.shopping.ShoppingListSummary
import app.lekker.shopping.Suggestion
import com.sun.net.httpserver.HttpServer
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.forms.formData
import io.ktor.client.request.forms.submitFormWithBinaryData
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import java.net.InetSocketAddress
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Imports from a pretend Bring, answering the way its API is documented by the bring-api project. */
class BringTest {
    private lateinit var server: HttpServer
    private val realApi = BringClient.apiUrl
    private val realWeb = BringClient.webUrl
    private val noon = now().withHour(12).withMinute(0).withSecond(0).withNano(0)
    private fun daysAgo(days: Long, minute: Int = 0) = noon.minusDays(days).withMinute(minute).toInstant().toString()

    private fun activity(type: String, at: String, user: String, vararg items: String) =
        """{"type": "$type", "content": {"uuid": "x", "sessionDate": "$at", "publicUserUuid": "$user", "items": [${items.joinToString(",")}]}}"""
    private fun item(id: String, spec: String = "", urgent: Boolean = false) =
        """{"uuid": "u", "itemId": "$id", "specification": "$spec", "attributes": [${if (urgent) """{"type": "PURCHASE_CONDITIONS", "content": {"urgent": true, "convenient": false}}""" else ""}]}"""

    private fun answer(path: String): String? = when (path) {
        "/bringusers/me/lists" -> """{"lists": [{"listUuid": "big", "name": "Big Shop List", "theme": "t"}, {"listUuid": "xmas", "name": "Christmas", "theme": "t"}]}"""
        "/bringusersettings/me" -> """{"usersettings": [], "userlistsettings": [{"listUuid": "big", "usersettings": [{"key": "listArticleLanguage", "value": "en-GB"}]}]}"""
        "/v2/bringusers/me" -> """{"userLocale": {"language": "en", "country": "GB"}}"""
        "/locale/articles.en-GB.json" -> """{"Milch": "Milk", "Kartoffeln": "Potatoes"}"""
        "/v2/bringlists/big" -> """{"uuid": "big", "status": "SHARED", "items": {"purchase": [${item("Milch", "2 l")}, ${item("Kartoffeln", "the small ones", urgent = true)}, ${item("Cat litter")}], "recently": [${item("Olive oil", "500 ml")}, ${item("Salt")}, ${item("Cat litter")}]}}"""
        "/v2/bringstatistics/history/list/big/Olive oil" -> """{"listUuid": "big", "itemId": "Olive oil", "action": "RECENTLY", "publicUserUuid": "p-joe", "dateTimeUtc": "${daysAgo(200)}"}"""
        "/v2/bringstatistics/cycletime/big" -> """{"predictions": [{"itemId": "Milch", "listUuid": "big", "cycle": 7.0, "currentCycle": 1.0, "lastPurchase": "${daysAgo(10, 9).removeSuffix("Z")}"}, {"itemId": "Kartoffeln", "listUuid": "big", "cycle": 7.0, "currentCycle": 1.0, "lastPurchase": "${daysAgo(150).removeSuffix("Z")}"}], "suggestions": []}"""
        "/v2/bringlists/xmas" -> """{"uuid": "xmas", "status": "REGISTERED", "items": {"purchase": [${item("Pastinaken")}], "recently": []}}"""
        "/v2/bringlists/big/users" -> """{"users": [{"publicUuid": "p-joe", "name": "Joseph", "email": "JOE@example.com"}, {"publicUuid": "p-sam", "name": "Sam", "email": null}]}"""
        "/v2/bringlists/xmas/users" -> """{"users": []}"""
        "/v2/bringlists/big/activity" -> """{"timestamp": "${daysAgo(0)}", "totalEvents": 40, "timeline": [
            ${activity("LIST_ITEMS_REMOVED", daysAgo(10, 5), "p-joe", item("Milch", "2 l"))},
            ${activity("LIST_ITEMS_ADDED", daysAgo(10, 3), "p-joe", item("Milch"))},
            ${activity("LIST_ITEMS_REMOVED", daysAgo(10, 1), "p-joe", item("Milch", "2 l"), item("Cat litter"))},
            ${activity("LIST_ITEMS_REMOVED", daysAgo(100), "p-sam", item("Milch"))}
        ]}"""
        "/v2/bringlists/xmas/activity" -> """{"timestamp": "${daysAgo(0)}", "totalEvents": 0, "timeline": []}"""
        else -> null
    }

    @BeforeTest
    fun start() {
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { ex ->
            val path = ex.requestURI.path
            val (status, body) = when {
                path == "/v2/bringauth" ->
                    if (ex.requestBody.readBytes().decodeToString() == "email=joe%40example.com&password=p%26ss") {
                        200 to """{"uuid": "me", "publicUuid": "p-joe", "bringListUUID": "big", "access_token": "tok", "refresh_token": "r", "token_type": "Bearer", "expires_in": 604799}"""
                    } else 401 to """{"message": "no"}"""
                !path.startsWith("/locale/") && ex.requestHeaders.getFirst("Authorization") != "Bearer tok" -> 401 to "{}"
                else -> answer(path)?.let { 200 to it } ?: (404 to "nope")
            }
            val bytes = body.toByteArray()
            ex.sendResponseHeaders(status, bytes.size.toLong())
            ex.responseBody.use { it.write(bytes) }
        }
        server.start()
        BringClient.apiUrl = "http://127.0.0.1:${server.address.port}/"
        BringClient.webUrl = BringClient.apiUrl
    }

    @AfterTest
    fun stop() {
        server.stop(0)
        BringClient.apiUrl = realApi
        BringClient.webUrl = realWeb
    }

    private val login = mapOf("email" to "joe@example.com", "password" to "p&ss")

    private suspend fun HttpClient.mainList() = getJson<List<ShoppingListSummary>>("/api/shopping-lists").first().id

    private data class Bought(val name: String, val amount: Double?, val unit: String?, val by: Long?)

    private fun bought(): List<Bought> = Db.dataSource.connection.use { c ->
        c.createStatement().executeQuery("SELECT name, amount, unit, bought_by FROM purchases ORDER BY bought_at DESC, name").use { r ->
            buildList { while (r.next()) add(Bought(r.getString(1), r.getObject(2) as Double?, r.getString(3), r.getObject(4) as Long?)) }
        }
    }

    @Test
    fun `connecting checks the password and asks where each list goes`() = lekkerTest {
        val joe = signedIn()
        suspend fun connect(password: String) = joe.submitFormWithBinaryData("/api/import/bring/account/connect", formData {
            append("email", "joe@example.com")
            append("password", password)
        })
        val bad = connect("wrong")
        assertEquals(HttpStatusCode.BadRequest, bad.status)
        assertTrue("refused that email and password" in bad.bodyAsText())

        val fields = connect("p&ss").ensureOk().body<List<ImportField>>()
        assertEquals(listOf("items-big", "history-big", "items-xmas", "history-xmas"), fields.map { it.id })
        val goesOn = fields.first() as ImportField.Dropdown
        assertEquals("${joe.mainList()}", goesOn.default)
        assertEquals(listOf("Shopping", "Nowhere, leave it out"), goesOn.options.map { it.label })
    }

    @Test
    fun `imports what's on the lists and what was bought`() = lekkerTest {
        val joe = signedIn()
        val list = joe.mainList()
        joe.postJson<ShoppingItemDto>("/api/shopping-lists/$list/items", obj("text" to "cat litter"))
        val preview = joe.runImport("/api/import/bring/account", login + mapOf("items-big" to "$list", "items-xmas" to "none"))
        assertEquals(RunStatus.PREVIEWED, preview.status, preview.error)
        assertEquals(
            listOf("Milk" to Outcome.CREATE, "Potatoes" to Outcome.CREATE, "Cat litter" to Outcome.LINK),
            preview.items(ImportKind.ITEMS).map { it.name to it.outcome },
        )
        assertEquals(listOf("Milk", "Cat litter", "Milk", "Potatoes", "Olive oil"), preview.items(ImportKind.PURCHASES).map { it.name }, "ticked twice in a day is once")
        assertEquals(1, preview.report!!.warnings.size, "says Bring kept some history back")
        assertEquals(1, joe.getJson<ShoppingListDetail>("/api/shopping-lists/$list").items.size)
        assertEquals(emptyList(), bought())

        // One kind at a time.
        joe.postJson<ImportRunDto>("/api/import/runs/${preview.id}/apply", obj("kinds" to listOf("purchases")))
        assertEquals(RunStatus.PREVIEWED, joe.awaitRun(preview.id).status)
        val joeId = 1L
        assertEquals(
            listOf(Bought("Cat litter", null, null, joeId), Bought("Milk", 2.0, "l", joeId), Bought("Milk", null, null, null),
                Bought("Olive oil", 500.0, "ml", joeId), Bought("Potatoes", null, null, null)).sortedBy { it.name },
            bought().sortedBy { it.name },
        )
        val milk = joe.getJson<List<Suggestion>>("/api/shopping-suggestions").first { it.name == "Milk" }
        assertEquals(2, milk.uses)
        assertTrue(milk.score in 0.7..1.0, "old purchases count for less, was ${milk.score}")

        joe.postJson<ImportRunDto>("/api/import/runs/${preview.id}/apply", obj("kinds" to listOf("items")))
        assertEquals(RunStatus.DONE, joe.awaitRun(preview.id).status)
        val items = joe.getJson<ShoppingListDetail>("/api/shopping-lists/$list").items.associateBy { it.name }
        assertEquals(setOf("cat litter", "Milk", "Potatoes"), items.keys)
        assertEquals(2.0 to "l", items.getValue("Milk").let { it.amount to it.unit })
        assertNull(items.getValue("Milk").note)
        assertEquals("the small ones" to "urgent", items.getValue("Potatoes").let { it.note to it.priority })
        assertEquals("Bring!", joe.getJson<List<ItemEventDto>>("/api/shopping-items/${items.getValue("Milk").id}/history").single().details.via)

        // Nothing twice.
        val again = joe.runImport("/api/import/bring/account", login + mapOf("items-big" to "$list", "items-xmas" to "none", "preview" to "false"))
        assertEquals(RunStatus.DONE, again.status, again.error)
        assertEquals(setOf(Outcome.LINK), again.report!!.sections.flatMap { it.items }.map { it.outcome }.toSet())
        assertEquals(5, bought().size)
        val settings = Db.dataSource.connection.use { c -> c.createStatement().executeQuery("SELECT string_agg(settings, '') FROM import_runs").use { it.next(); it.getString(1) } }
        assertTrue("p&ss" !in settings)
    }

    @Test
    fun `names Bring hasn't translated still come across in English`() {
        assertEquals(mapOf("Pastinaken" to "Parsnips", "Milch" to "Milk"), BringClient("joe@example.com", "p&ss").names("big").filterKeys { it in setOf("Pastinaken", "Milch") })
    }

    @Test
    fun `finds the catalogue for a language`() {
        fun of(language: String, country: String) = BringClient.localeOf(BringClient.Locale(language, country))
        assertEquals(listOf("en-GB", "de-DE", "fr-FR", "sv-SE", "en-GB"), listOf(of("en", "GB"), of("de", "LU"), of("fr", "BE"), of("sv", "FI"), of("xx", "XX")))
        assertTrue(of("en", "IE").startsWith("en-"))
    }
}
