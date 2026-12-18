package app.lekker

import app.lekker.imports.ImportResult
import app.lekker.imports.UrlImport
import app.lekker.ingredients.CategoryDto
import app.lekker.ingredients.IngredientDto
import app.lekker.recipes.RecipeDetail
import app.lekker.recipes.RecipeSummary
import io.ktor.client.call.body
import io.ktor.client.request.forms.formData
import io.ktor.client.request.forms.submitFormWithBinaryData
import io.ktor.http.Headers
import io.ktor.http.HttpHeaders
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

    private suspend fun io.ktor.client.HttpClient.upload(bytes: ByteArray) =
        submitFormWithBinaryData("/api/import/tandoor", formData {
            append("file", bytes, Headers.build {
                append(HttpHeaders.ContentType, "application/zip")
                append(HttpHeaders.ContentDisposition, "filename=\"export.zip\"")
            })
        }).ensureOk().body<ImportResult>()

    @Test
    fun `imports a Tandoor export`() = lekkerTest {
        val joe = signedIn()
        val result = joe.upload(tandoorExport())
        assertEquals(listOf("Chicken Tikka Masala", "Second curry"), result.imported)
        assertEquals(1, result.failed.size)
        assertEquals(listOf("Dose"), result.unknownUnits)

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
        assertEquals(emptyList(), again.imported)
        assertEquals(2, again.skipped.size)
    }

    @Test
    fun `reads schema org recipes from web pages`() {
        val s = UrlImport.parse(fixture("bbc-style.html"), "https://example.com/recipes/lemon")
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
        assertEquals(75, UrlImport.minutes("PT1H15M"))
    }

    @Test
    fun `refuses private addresses`() {
        val e = runCatching { UrlImport.checkUrl("http://192.168.1.10/recipe") }.exceptionOrNull()
        assertEquals("Lekker only imports from public websites", e?.message)
        assertEquals("Use an http or https link", runCatching { UrlImport.checkUrl("file:///etc/passwd") }.exceptionOrNull()?.message)
        for (host in listOf("http://[fd12::1]/", "http://100.101.102.103/", "http://127.0.0.1:5432/", "http://169.254.169.254/")) {
            assertEquals("Lekker only imports from public websites", runCatching { UrlImport.checkUrl(host) }.exceptionOrNull()?.message, host)
        }
        assertTrue(UrlImport.isPublic(InetAddress.getByName("93.184.215.14")))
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
