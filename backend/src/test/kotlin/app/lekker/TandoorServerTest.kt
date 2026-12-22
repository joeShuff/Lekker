package app.lekker

import app.lekker.core.Db
import app.lekker.imports.ImportField
import app.lekker.imports.ImportKind
import app.lekker.imports.ImportRunDto
import app.lekker.imports.Outcome
import app.lekker.imports.RunStatus
import app.lekker.plan.MealDto
import app.lekker.recipes.RecipeDetail
import app.lekker.recipes.RecipeSummary
import com.sun.net.httpserver.HttpServer
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.forms.formData
import io.ktor.client.request.forms.submitFormWithBinaryData
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import java.net.InetSocketAddress
import java.time.LocalDate
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Imports from a pretend Tandoor server, answering the way Tandoor's API does. */
class TandoorServerTest {
    private lateinit var server: HttpServer
    private lateinit var url: String
    private val requests = mutableListOf<String>()
    private val today = LocalDate.now()
    private val lastWeek = today.minusDays(7).toString()
    private val longAgo = today.minusYears(1).toString()
    private val nextWeek = today.plusDays(7).toString()

    private fun recipe(id: Int, name: String) = ImportTest::class.java.getResource("/fixtures/tandoor-recipe.json")!!.readText()
        .replace("\"Chicken Tikka Masala\"", "\"$name\"")
        .replaceFirst("{", "{\"id\": $id, \"image\": \"https://recipes.example.com/media/recipes/$id.png\",")

    private fun page(results: String, next: String? = null, count: Int? = null) =
        """{"count": ${count ?: 0}, "next": ${next?.let { "\"$it\"" } ?: "null"}, "previous": null, "results": [$results]}"""

    @BeforeTest
    fun start() {
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { ex ->
            val path = ex.requestURI.path
            val query = ex.requestURI.rawQuery.orEmpty()
            synchronized(requests) { requests += "$path?$query" }
            val (status, type, body) = when {
                ex.requestHeaders.getFirst("Authorization") != "Bearer good-key" -> Triple(401, "application/json", """{"detail":"Invalid token."}""".toByteArray())
                path == "/api/meal-type/" -> Triple(200, "application/json", page("""{"id": 1, "name": "Dinner"}, {"id": 2, "name": "Lunch"}, {"id": 3, "name": "Supper"}""", count = 3).toByteArray())
                path == "/api/recipe/" && "page=2" !in query -> Triple(200, "application/json",
                    page("""{"id": 1, "name": "Curry"}""", next = "https://recipes.example.com/api/recipe/?page=2&page_size=100", count = 2).toByteArray())
                path == "/api/recipe/" -> Triple(200, "application/json", page("""{"id": 2, "name": "Stew"}""", count = 2).toByteArray())
                path.matches(Regex("/api/recipe/\\d+/")) -> {
                    val id = path.split('/')[3].toInt()
                    val name = mapOf(1 to "Curry", 2 to "Stew", 3 to "Pie")[id]
                    if (name == null) Triple(404, "application/json", "{}".toByteArray()) else Triple(200, "application/json", recipe(id, name).toByteArray())
                }
                path.startsWith("/media/") -> Triple(200, "image/png", pngBytes(400, 300))
                path == "/api/meal-plan/" -> {
                    // Like Tandoor: without dates, only the last 90 days.
                    val all = listOf(
                        """{"id": 10, "title": "", "recipe": {"id": 1, "name": "Curry"}, "servings": "2.0", "note": "", "from_date": "${longAgo}T18:00:00+01:00", "to_date": "${longAgo}T18:00:00+01:00", "meal_type": {"id": 1, "name": "Dinner"}}""",
                        """{"id": 11, "title": "", "recipe": {"id": 3, "name": "Pie"}, "servings": "4.0", "note": "With mash", "from_date": "${lastWeek}T12:00:00Z", "meal_type": {"id": 3, "name": "Supper"}}""",
                        """{"id": 12, "title": "Takeaway", "recipe": null, "servings": "1.0", "note": "", "from_date": "${lastWeek}T12:00:00Z", "meal_type": {"id": 2, "name": "Lunch"}}""",
                        """{"id": 13, "title": "", "recipe": {"id": 2, "name": "Stew"}, "servings": "2.0", "note": "", "from_date": "${nextWeek}T18:00:00Z", "meal_type": {"id": 1, "name": "Dinner"}}""",
                    )
                    val from = Regex("from_date=([\\d-]+)").find(query)?.groupValues?.get(1)?.let(LocalDate::parse) ?: today.minusDays(90)
                    val to = Regex("to_date=([\\d-]+)").find(query)?.groupValues?.get(1)?.let(LocalDate::parse) ?: today.plusDays(360)
                    val shown = all.filter { e -> LocalDate.parse(Regex("from_date\": \"([\\d-]+)").find(e)!!.groupValues[1]).let { it in from..to } }
                    Triple(200, "application/json", page(shown.joinToString(","), count = shown.size).toByteArray())
                }
                path == "/api/cook-log/" -> Triple(200, "application/json", page("""
                    {"id": 50, "recipe": 1, "servings": 2, "rating": 4, "comment": "Bit too hot", "created_at": "${longAgo}T19:30:00Z"},
                    {"id": 51, "recipe": 2, "servings": 2, "rating": 5, "comment": "", "created_at": "${lastWeek}T19:30:00Z"}
                """.trimIndent(), count = 2).toByteArray())
                else -> Triple(404, "text/plain", "nope".toByteArray())
            }
            ex.responseHeaders.add("Content-Type", type)
            ex.sendResponseHeaders(status, body.size.toLong())
            ex.responseBody.use { it.write(body) }
        }
        server.start()
        url = "http://127.0.0.1:${server.address.port}"
    }

    @AfterTest
    fun stop() = server.stop(0)

    private suspend fun HttpClient.connect(key: String = "good-key") =
        submitFormWithBinaryData("/api/import/tandoor/server/connect", formData {
            append("url", url)
            append("key", key)
        })

    @Test
    fun `connecting checks the key and offers a slot for each meal type`() = lekkerTest {
        val joe = signedIn()
        val bad = joe.connect("wrong")
        assertEquals(HttpStatusCode.BadRequest, bad.status)
        assertTrue("refused that API key" in bad.bodyAsText())

        val fields = joe.connect().ensureOk().body<List<ImportField>>()
        assertEquals(listOf("slot-1", "slot-2", "slot-3"), fields.map { it.id })
        assertEquals(listOf("dinner", "lunch", "dinner"), fields.map { (it as ImportField.Dropdown).default })
    }

    @Test
    fun `imports recipes and meal history from Tandoor`() = lekkerTest {
        val joe = signedIn()
        val values = mapOf("url" to url, "key" to "good-key", "slot-3" to "lunch", "cooklog" to "true")
        val preview = joe.runImport("/api/import/tandoor/server", values)
        assertEquals(RunStatus.PREVIEWED, preview.status, preview.error)
        assertTrue(requests.any { it.startsWith("/api/meal-plan/?from_date=2000-01-01&to_date=") }, "asks for every meal, not 90 days")
        assertTrue(requests.contains("/api/recipe/?page=2&page_size=100"), "the next page is fetched from the typed host")
        assertEquals(listOf("Curry", "Stew", "Pie"), preview.items(ImportKind.RECIPES).map { it.name })
        assertEquals(5, preview.items(ImportKind.MEALS).size, "4 planned and one cook with no plan")

        joe.postJson<ImportRunDto>("/api/import/runs/${preview.id}/apply", obj("kinds" to listOf("recipes", "meals")))
        val done = joe.awaitRun(preview.id)
        assertEquals(RunStatus.DONE, done.status)

        val recipes = joe.getJson<List<RecipeSummary>>("/api/recipes").associateBy { it.name }
        assertNotNull(recipes.getValue("Curry").coverPhotoId, "photo fetched from the typed host")
        val plan = (joe.getJson<List<MealDto>>("/api/meal-plan?from=${today.minusYears(1)}&to=${today.minusYears(1)}") +
            joe.getJson<List<MealDto>>("/api/meal-plan?from=${today.minusDays(30)}&to=${today.plusDays(30)}"))
        val curry = plan.single { it.date == longAgo }
        assertEquals(recipes.getValue("Curry").id, curry.recipeId)
        assertEquals("Rated 4 out of 5. Bit too hot", curry.comment)
        assertEquals(2, curry.servings)
        val pie = plan.single { it.recipeId == recipes.getValue("Pie").id }
        assertEquals("lunch", pie.slot, "Supper was mapped to lunch")
        assertEquals("With mash", pie.note)
        assertNull(plan.single { it.title == "Takeaway" }.recipeId)
        assertEquals(nextWeek, plan.single { it.recipeId == recipes.getValue("Stew").id && !it.done }.date, "future meals come too")
        val cooked = plan.single { it.recipeId == recipes.getValue("Stew").id && it.done }
        assertEquals(lastWeek, cooked.date)
        assertEquals("Rated 5 out of 5.", cooked.comment)

        // The settings are kept with the run, the key isn't.
        val runRow = Db.dataSource.connection.use { c -> c.createStatement().executeQuery("SELECT settings FROM import_runs").use { it.next(); it.getString(1) } }
        assertTrue("good-key" !in runRow && url in runRow)
    }

    @Test
    fun `meals bring their recipes even when recipes aren't imported`() = lekkerTest {
        val joe = signedIn()
        joe.postJson<RecipeDetail>("/api/recipes", obj("name" to "Curry"))
        val run = joe.runImport("/api/import/tandoor/server", mapOf(
            "url" to url, "key" to "good-key", "recipes" to "false", "future" to "false", "preview" to "false",
        ))
        assertEquals(RunStatus.DONE, run.status, run.error)
        assertEquals(listOf("Pie" to Outcome.CREATE), run.items(ImportKind.RECIPES).map { it.name to it.outcome })
        assertTrue(requests.none { it.startsWith("/api/recipe/?") }, "doesn't list every recipe")
        assertEquals(setOf("Curry", "Pie"), joe.getJson<List<RecipeSummary>>("/api/recipes").map { it.name }.toSet())
        assertEquals(3, run.items(ImportKind.MEALS).size, "no future meal")
    }

    @Test
    fun `a missing key is reported, not a crash`() {
        val empty = app.lekker.imports.CheckedInput.check(emptyList(), emptyMap(), emptyMap())
        val e = runCatching { kotlinx.coroutines.runBlocking { app.lekker.imports.providers.tandoor.TandoorServer.connect(empty) } }.exceptionOrNull()
        assertTrue(e is app.lekker.imports.ImportProblem, "was $e")
        assertEquals("Tandoor URL is needed", e.message)
    }

    @Test
    fun `a wrong address says so`() = lekkerTest {
        val joe = signedIn()
        val res = joe.submitFormWithBinaryData("/api/import/tandoor/server/connect", formData {
            append("url", "$url/not-tandoor")
            append("key", "good-key")
        })
        assertEquals(HttpStatusCode.BadRequest, res.status)
        assertTrue("404" in res.bodyAsText())
    }
}
