package app.lekker

import app.lekker.auth.MeResponse
import app.lekker.core.db
import app.lekker.history.householdEvents
import app.lekker.imports.CheckedInput
import app.lekker.imports.FieldOption
import app.lekker.imports.ImportAction
import app.lekker.imports.ImportField
import app.lekker.imports.ImportInput
import app.lekker.imports.ImportKind
import app.lekker.imports.ImportProvider
import app.lekker.imports.ImportRegistry
import app.lekker.imports.ImportSink
import app.lekker.imports.ShowWhen
import app.lekker.imports.TextKind
import app.lekker.imports.ImportProviderDto
import app.lekker.imports.ImportRunDto
import app.lekker.imports.Outcome
import app.lekker.imports.RunStatus
import app.lekker.imports.SafeHttp
import app.lekker.imports.providers.website.JsonLdRecipe
import app.lekker.ingredients.CategoryDto
import app.lekker.ingredients.IngredientDto
import app.lekker.plan.MealDto
import app.lekker.recipes.RecipeDetail
import app.lekker.recipes.RecipeSummary
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.forms.formData
import io.ktor.client.request.forms.submitFormWithBinaryData
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.statement.bodyAsText
import io.ktor.http.Headers
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.delay
import java.io.ByteArrayOutputStream
import java.net.InetAddress
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private fun zip(vararg files: Pair<String, ByteArray>): ByteArray {
    val out = ByteArrayOutputStream()
    ZipOutputStream(out).use { z -> files.forEach { (n, b) -> z.putNextEntry(ZipEntry(n)); z.write(b); z.closeEntry() } }
    return out.toByteArray()
}

private fun fixture(name: String) = ImportTest::class.java.getResource("/fixtures/$name")!!.readText()

/** Starts an import with form [values] and an optional file, as the Import page does. */
suspend fun HttpClient.startImport(path: String, values: Map<String, String>, file: Pair<String, ByteArray>? = null) =
    submitFormWithBinaryData(path, formData {
        values.forEach { (k, v) -> append(k, v) }
        file?.let { (field, bytes) ->
            append(field, bytes, Headers.build {
                append(HttpHeaders.ContentType, "application/zip")
                append(HttpHeaders.ContentDisposition, "filename=\"export.zip\"")
            })
        }
    })

/** Waits for a run to stop running. */
suspend fun HttpClient.awaitRun(id: Long): ImportRunDto {
    repeat(200) {
        val run = getJson<ImportRunDto>("/api/import/runs/$id")
        if (run.status != RunStatus.RUNNING) return run
        delay(50)
    }
    error("Import $id didn't finish")
}

suspend fun HttpClient.runImport(path: String, values: Map<String, String>, file: Pair<String, ByteArray>? = null): ImportRunDto =
    awaitRun(startImport(path, values, file).ensureOk().body<ImportRunDto>().id)

fun ImportRunDto.items(kind: ImportKind) = report!!.sections.first { it.kind == kind }.items

class ImportTest {
    private fun tandoorExport(): ByteArray {
        val json = fixture("tandoor-recipe.json")
        val second = json.replace("Chicken Tikka Masala", "Second curry")
        return zip(
            "12.zip" to zip("recipe.json" to json.toByteArray(), "image.png" to pngBytes(400, 300)),
            "13.zip" to zip("recipe.json" to second.toByteArray()),
            "14.zip" to zip("recipe.json" to "{nope".toByteArray()),
        )
    }

    private suspend fun HttpClient.upload(bytes: ByteArray, vararg values: Pair<String, String>) =
        runImport("/api/import/tandoor/export", mapOf("preview" to "false") + values, "file" to bytes)

    @Test
    fun `lists the providers it finds`() = lekkerTest {
        val joe = signedIn()
        val providers = joe.getJson<List<ImportProviderDto>>("/api/import/providers")
        assertEquals(listOf("bring", "fake", "tandoor", "website"), providers.map { it.id })
        assertEquals(listOf("bring"), providers.filter { it.shoppingOnly }.map { it.id })
        val export = providers.first { it.id == "tandoor" }.actions.first { it.id == "export" }
        assertEquals(listOf("file", "existing", "preview"), export.fields.map { it.id })
        val link = providers.first { it.id == "website" }.actions.single()
        assertEquals(listOf("url"), link.fields.map { it.id }, "a single-recipe action has no preview")
    }

    @Test
    fun `imports a Tandoor export`() = lekkerTest {
        val joe = signedIn()
        val run = joe.upload(tandoorExport())
        assertEquals(RunStatus.DONE, run.status)
        val items = run.items(ImportKind.RECIPES)
        assertEquals(listOf("Chicken Tikka Masala", "Second curry"), items.filter { it.outcome == Outcome.CREATE }.map { it.name })
        assertEquals(1, items.count { it.outcome == Outcome.FAIL })
        assertTrue(items.all { it.applied })
        assertTrue(run.report!!.warnings.single().endsWith(": Dose."))
        // One line in the household's history, not one for each recipe.
        val home = joe.getJson<MeResponse>("/api/me").currentHouseholdId!!
        val event = db { householdEvents(home) }.single()
        assertEquals(listOf("imported", "Tandoor", mapOf("recipes" to 2)), listOf(event.kind, event.name, event.details.imported))

        val summary = joe.getJson<List<RecipeSummary>>("/api/recipes").first { it.name == "Chicken Tikka Masala" }
        assertNotNull(summary.coverPhotoId)
        val r = joe.getJson<RecipeDetail>("/api/recipes/${summary.id}")
        assertEquals(20, r.prepMinutes)
        assertEquals(40, r.cookMinutes)
        assertEquals(listOf("curry", "freezable"), r.tags)
        assertEquals(listOf("Chicken thigh", "Chopped tomatoes", "Garam masala", "Salt"), r.ingredients.map { it.name })
        val (chicken, tomatoes, masala, salt) = r.ingredients
        assertEquals(600.0, chicken.amount); assertEquals("g", chicken.unit); assertEquals("diced", chicken.note); assertNull(chicken.section)
        assertEquals("For the sauce", tomatoes.section); assertNull(tomatoes.unit); assertEquals("Dose", tomatoes.note)
        assertEquals("tbsp", masala.unit); assertEquals(2.5, masala.amount)
        assertNull(salt.amount); assertEquals("to taste", salt.note)
        assertEquals(listOf(30, 25), r.steps.map { it.minutes })
        assertEquals("**Marinate**\nMix the chicken with yoghurt and spices.", r.steps.first().text)

        val chickenIng = joe.getJson<List<IngredientDto>>("/api/ingredients").first { it.name == "Chicken thigh" }
        assertEquals("Chicken thighs", chickenIng.pluralName)
        assertEquals("Meat & fish", chickenIng.categoryName)
        assertEquals(0, joe.getJson<List<CategoryDto>>("/api/categories").count { it.name == "Meat" }, "no near-duplicate aisle")

        // Importing again skips what's already there.
        val again = joe.upload(tandoorExport())
        assertEquals(listOf(Outcome.SKIP, Outcome.SKIP, Outcome.FAIL), again.items(ImportKind.RECIPES).map { it.outcome })
        assertEquals(2, joe.getJson<List<RecipeSummary>>("/api/recipes").size)
    }

    @Test
    fun `previews an export, then imports it`() = lekkerTest {
        val joe = signedIn()
        // A recipe fixed up by hand in Lekker, which Tandoor also has.
        val mine = joe.postJson<RecipeDetail>("/api/recipes", obj("name" to "chicken tikka masala", "photoIds" to emptyList<Long>()))

        val preview = joe.runImport("/api/import/tandoor/export", emptyMap(), "file" to tandoorExport())
        assertEquals(RunStatus.PREVIEWED, preview.status)
        assertEquals(listOf(Outcome.LINK, Outcome.CREATE, Outcome.FAIL), preview.items(ImportKind.RECIPES).map { it.outcome })
        assertTrue(preview.items(ImportKind.RECIPES).none { it.applied })
        assertEquals(1, joe.getJson<List<RecipeSummary>>("/api/recipes").size, "a preview saves nothing")

        joe.postJson<ImportRunDto>("/api/import/runs/${preview.id}/apply", obj("kinds" to listOf("recipes")))
        val done = joe.awaitRun(preview.id)
        assertEquals(RunStatus.DONE, done.status)
        val linked = done.items(ImportKind.RECIPES).first()
        assertEquals(mine.id, linked.lekkerId)
        assertEquals(listOf("chicken tikka masala", "Second curry"), joe.getJson<List<RecipeSummary>>("/api/recipes").map { it.name }.sortedBy { it.lowercase() })
        assertEquals(emptyList(), joe.getJson<RecipeDetail>("/api/recipes/${mine.id}").ingredients, "left as it was")

        // Applying twice isn't possible.
        val res = joe.post("/api/import/runs/${preview.id}/apply") { jsonBody(obj("kinds" to listOf("recipes"))) }
        assertEquals(HttpStatusCode.BadRequest, res.status)

        // Choosing to replace overwrites it, and it was linked, so it's found by its Tandoor id now.
        val replaced = joe.upload(tandoorExport(), "existing" to "update")
        assertEquals(listOf(Outcome.UPDATE, Outcome.UPDATE, Outcome.FAIL), replaced.items(ImportKind.RECIPES).map { it.outcome })
        assertEquals("Chicken Tikka Masala", joe.getJson<RecipeDetail>("/api/recipes/${mine.id}").name)
        assertEquals(4, joe.getJson<RecipeDetail>("/api/recipes/${mine.id}").ingredients.size)
    }

    @Test
    fun `imports meal history linked to its recipes`() = lekkerTest {
        val joe = signedIn()
        val soup = joe.postJson<RecipeDetail>("/api/recipes", obj("name" to "Soup"))
        val values = mapOf(
            "recipeList" to "1:Curry;2:Stew",
            "meals" to "m1:2026-01-05:dinner:1;m2:2026-01-06:dinner:Soup;m3:2026-01-07:lunch:Toast;m4:2026-01-08:dinner:2",
        )
        val preview = joe.runImport("/api/import/fake/history", values)
        assertEquals(RunStatus.PREVIEWED, preview.status)
        assertEquals(listOf("Fake warning"), preview.report!!.warnings)
        val meals = preview.items(ImportKind.MEALS)
        assertEquals(listOf("2026-01-08", "2026-01-07", "2026-01-06", "2026-01-05"), meals.map { it.date }, "newest first")
        assertTrue(meals.first { it.name == "Toast" }.reason!!.contains("no recipe called"))

        // Meals alone: the curry and stew come with them, so they aren't left pointing at nothing.
        joe.postJson<ImportRunDto>("/api/import/runs/${preview.id}/apply", obj("kinds" to listOf("meals")))
        val after = joe.awaitRun(preview.id)
        assertEquals(RunStatus.DONE, after.status, "every recipe came in with its meals")
        val plan = joe.getJson<List<MealDto>>("/api/meal-plan?from=2026-01-01&to=2026-01-31")
        assertEquals(4, plan.size)
        val recipes = joe.getJson<List<RecipeSummary>>("/api/recipes").associate { it.name to it.id }
        assertEquals(recipes["Curry"], plan.first { it.date == "2026-01-05" }.recipeId)
        assertEquals(soup.id, plan.first { it.date == "2026-01-06" }.recipeId)
        assertNull(plan.first { it.date == "2026-01-07" }.recipeId)
        assertEquals("Toast", plan.first { it.date == "2026-01-07" }.title)
        assertEquals("Lovely", plan.first().comment)

        // Again, without recipes: nothing new.
        val again = joe.runImport("/api/import/fake/history", values + ("recipes" to "false") + ("preview" to "false"))
        assertEquals(RunStatus.DONE, again.status)
        assertEquals(listOf(Outcome.SKIP), again.items(ImportKind.MEALS).map { it.outcome }.distinct())
        assertEquals(4, joe.getJson<List<MealDto>>("/api/meal-plan?from=2026-01-01&to=2026-01-31").size)
    }

    @Test
    fun `the preview can leave recipes out or link them to Lekker's`() = lekkerTest {
        val joe = signedIn()
        val wraps = joe.postJson<RecipeDetail>("/api/recipes", obj("name" to "Crispy Chicken Goujon Wraps"))
        val values = mapOf(
            "recipeList" to "1:Crispy Chicken Goujons Wraps;2:Stew;3:Pie",
            "meals" to "m1:2026-02-01:dinner:1;m2:2026-02-02:dinner:2;m3:2026-02-03:dinner:3",
        )
        val preview = joe.runImport("/api/import/fake/history", values)
        val renamed = preview.items(ImportKind.RECIPES).first { it.sourceRecipe == "1" }
        assertEquals(Outcome.CREATE, renamed.outcome)
        assertEquals(wraps.id, renamed.suggestion?.id, "a near name is offered")
        assertNull(preview.items(ImportKind.RECIPES).first { it.name == "Pie" }.suggestion)

        val path = "/api/import/runs/${preview.id}/choices"
        joe.putJson<ImportRunDto>(path, obj("sourceRecipe" to "1", "kind" to "link", "recipeId" to wraps.id))
        val chosen = joe.putJson<ImportRunDto>(path, obj("sourceRecipe" to "2", "kind" to "omit"))
        val recipes = chosen.items(ImportKind.RECIPES).associateBy { it.sourceRecipe }
        assertEquals(Outcome.LINK, recipes["1"]!!.outcome)
        assertEquals(wraps.id, recipes["1"]!!.lekkerId)
        assertTrue(recipes["1"]!!.chosen)
        assertEquals(Outcome.OMIT, recipes["2"]!!.outcome)
        val meals = chosen.items(ImportKind.MEALS).associateBy { it.date }
        assertEquals("For \"Crispy Chicken Goujon Wraps\"", meals["2026-02-01"]!!.reason)
        assertTrue(meals["2026-02-02"]!!.reason!!.contains("left out"))
        assertEquals("3", meals["2026-02-03"]!!.sourceRecipe)

        // Someone else's recipe, or one that isn't there, is refused.
        assertEquals(HttpStatusCode.NotFound, joe.put(path) { jsonBody(obj("sourceRecipe" to "3", "kind" to "link", "recipeId" to 99999)) }.status)
        assertEquals(HttpStatusCode.NotFound, joe.put(path) { jsonBody(obj("sourceRecipe" to "9", "kind" to "omit")) }.status)

        joe.postJson<ImportRunDto>("/api/import/runs/${preview.id}/apply", obj("kinds" to listOf("recipes", "meals")))
        val done = joe.awaitRun(preview.id)
        assertEquals(RunStatus.DONE, done.status)
        val names = joe.getJson<List<RecipeSummary>>("/api/recipes").map { it.name }.sorted()
        assertEquals(listOf("Crispy Chicken Goujon Wraps", "Pie"), names)
        val plan = joe.getJson<List<MealDto>>("/api/meal-plan?from=2026-02-01&to=2026-02-28").associateBy { it.date }
        assertEquals(wraps.id, plan["2026-02-01"]!!.recipeId)
        assertNull(plan["2026-02-02"]!!.recipeId)
        assertNotNull(plan["2026-02-03"]!!.recipeId)
        assertEquals(HttpStatusCode.BadRequest, joe.put(path) { jsonBody(obj("sourceRecipe" to "1", "kind" to "omit")) }.status)

        // The link is remembered: next time the renamed recipe is already there.
        val again = joe.runImport("/api/import/fake/history", values)
        val remembered = again.items(ImportKind.RECIPES).first { it.sourceRecipe == "1" }
        assertEquals(Outcome.SKIP, remembered.outcome)
        assertEquals(wraps.id, remembered.lekkerId)
    }

    @Test
    fun `checks the form and reports problems`() = lekkerTest {
        val joe = signedIn()
        val noFile = joe.startImport("/api/import/tandoor/export", emptyMap())
        assertEquals(HttpStatusCode.BadRequest, noFile.status)
        assertTrue("Export file" in noFile.bodyAsText())
        val badChoice = joe.startImport("/api/import/tandoor/export", mapOf("existing" to "delete"), "file" to tandoorExport())
        assertEquals(HttpStatusCode.BadRequest, badChoice.status)
        val badUrl = joe.startImport("/api/import/website/link", mapOf("url" to "ftp://x"))
        assertEquals(HttpStatusCode.BadRequest, badUrl.status)
        assertEquals(HttpStatusCode.NotFound, joe.startImport("/api/import/nope/export", emptyMap()).status)

        val failed = joe.runImport("/api/import/fake/history", mapOf("fail" to "That API key was refused"))
        assertEquals(RunStatus.FAILED, failed.status)
        assertEquals("That API key was refused", failed.error)
        assertEquals(listOf(failed.id), joe.getJson<List<ImportRunDto>>("/api/import/runs").map { it.id })

        val notZip = joe.runImport("/api/import/tandoor/export", mapOf("preview" to "false"), "file" to "{nope".toByteArray())
        assertEquals(Outcome.FAIL, notZip.items(ImportKind.RECIPES).single().outcome)
    }

    @Test
    fun `refuses broken plugins`() {
        fun action(vararg fields: ImportField) = object : ImportAction {
            override val id = "a"; override val name = "A"; override val description = ""
            override val fields = fields.toList()
            override suspend fun run(input: ImportInput, out: ImportSink) {}
        }
        fun provider(id: String, vararg fields: ImportField) = object : ImportProvider {
            override val id = id; override val name = id; override val description = ""; override val icon = "x"
            override val actions = listOf(action(*fields))
        }
        val opts = listOf(FieldOption("a", "A"))
        assertTrue(runCatching { ImportRegistry(listOf(provider("x"), provider("x"))) }.isFailure, "duplicate ids")
        assertTrue(runCatching { ImportRegistry(listOf(provider("Bad Id"))) }.isFailure)
        assertTrue(runCatching { ImportRegistry(listOf(provider("x", ImportField.Dropdown("d", "D", opts, default = "b")))) }.isFailure)
        assertTrue(runCatching { ImportRegistry(listOf(provider("x", ImportField.Text("t", "T", showWhen = ShowWhen("nope", "true"))))) }.isFailure)
        assertTrue(runCatching { ImportRegistry(listOf(provider("x", ImportField.Text("preview", "T")))) }.isFailure)
        ImportRegistry(listOf(provider("x", ImportField.Dropdown("d", "D", opts, default = "a"))))
    }

    @Test
    fun `hidden fields aren't required`() {
        val fields = listOf(
            ImportField.Checkbox("meals", "Meals"),
            ImportField.Date("from", "From", required = true, showWhen = ShowWhen("meals", "true")),
            ImportField.Number("n", "N", min = 1, max = 5),
        )
        assertNull(CheckedInput.check(fields, emptyMap(), emptyMap()).date("from"))
        assertEquals("From is needed", runCatching { CheckedInput.check(fields, mapOf("meals" to "true"), emptyMap()) }.exceptionOrNull()?.message)
        val ok = CheckedInput.check(fields, mapOf("meals" to "on", "from" to "2025-01-02", "n" to "3"), emptyMap())
        assertEquals(java.time.LocalDate.of(2025, 1, 2), ok.date("from"))
        assertEquals(3, ok.number("n"))
        assertTrue(runCatching { CheckedInput.check(fields, mapOf("n" to "9"), emptyMap()) }.isFailure)
        val secret = listOf(ImportField.Text("key", "Key", kind = TextKind.PASSWORD), ImportField.Text("url", "URL"))
        assertEquals(mapOf("url" to "http://x"), CheckedInput.check(secret, mapOf("key" to "s3cret", "url" to "http://x"), emptyMap()).shown(secret))
    }

    @Test
    fun `reads schema org recipes from web pages`() {
        val s = JsonLdRecipe.parse(fixture("bbc-style.html"), "https://example.com/recipes/lemon")
        assertEquals("Lemon drizzle cake", s.input.name)
        assertEquals("A zesty & easy bake", s.input.description)
        assertEquals(8, s.input.servings)
        assertEquals(15, s.input.prepMinutes)
        assertEquals(45, s.input.cookMinutes)
        assertEquals(listOf("lemon", "cake", "baking", "dessert"), s.input.tags)
        assertEquals("https://example.com/img/cake.jpg", s.imageUrl)
        assertEquals(5, s.input.ingredients.size)
        assertEquals("unsalted butter", s.input.ingredients[0].name)
        assertEquals(1.5, s.input.ingredients[4].amount)
        assertEquals(3, s.input.steps.size)
        assertEquals("**Cake**\nHeat oven to 180C.", s.input.steps[0].text)
        assertEquals(75, JsonLdRecipe.minutes("PT1H15M"))
    }

    @Test
    fun `refuses private addresses`() {
        val e = runCatching { SafeHttp.checkUrl("http://192.168.1.10/recipe") }.exceptionOrNull()
        assertEquals("Lekker only imports from public websites", e?.message)
        assertEquals("Use an http or https link", runCatching { SafeHttp.checkUrl("file:///etc/passwd") }.exceptionOrNull()?.message)
        for (host in listOf("http://[fd12::1]/", "http://100.101.102.103/", "http://127.0.0.1:5432/", "http://169.254.169.254/")) {
            assertEquals("Lekker only imports from public websites", runCatching { SafeHttp.checkUrl(host) }.exceptionOrNull()?.message, host)
        }
        assertTrue(SafeHttp.isPublic(InetAddress.getByName("93.184.215.14")))
    }

    @Test
    fun `merge duplicate ingredients`() = lekkerTest {
        val joe = signedIn()
        joe.postJson<RecipeDetail>("/api/recipes", obj("name" to "A", "ingredients" to listOf(mapOf("name" to "Onion"))))
        joe.postJson<RecipeDetail>("/api/recipes", obj("name" to "B", "ingredients" to listOf(mapOf("name" to "Brown onions"))))
        val lib = joe.getJson<List<IngredientDto>>("/api/ingredients")
        val onion = lib.first { it.name == "Onion" }
        val brown = lib.first { it.name == "Brown onions" }
        val merged = joe.postJson<IngredientDto>("/api/ingredients/${brown.id}/merge", obj("intoId" to onion.id))
        assertEquals(2, merged.usageCount)
        assertEquals(1, joe.getJson<List<IngredientDto>>("/api/ingredients").size)
    }
}
