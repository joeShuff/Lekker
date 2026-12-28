package app.lekker

import app.lekker.auth.MeResponse
import app.lekker.ingredients.IngredientDto
import app.lekker.core.db
import app.lekker.photos.PhotoDto
import app.lekker.photos.Photos
import app.lekker.photos.insertPhoto
import app.lekker.recipes.RecipeDetail
import app.lekker.recipes.RecipeSummary
import app.lekker.recipes.RecipeUses
import app.lekker.recipes.TagCount
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.forms.formData
import io.ktor.client.request.forms.submitFormWithBinaryData
import io.ktor.client.request.get
import io.ktor.client.request.delete
import io.ktor.client.statement.readRawBytes
import io.ktor.http.Headers
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import java.awt.Color
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.apache.pdfbox.Loader
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.apache.pdfbox.text.PDFTextStripper

fun bolognese(vararg extra: Pair<String, Any?>) = obj(
    "name" to "Spaghetti bolognese",
    "servings" to 4,
    "prepMinutes" to 15,
    "cookMinutes" to 45,
    "tags" to listOf("Pasta", "freezable", "pasta"),
    "ingredients" to listOf(
        mapOf("name" to "Beef mince", "amount" to 500, "unit" to "g"),
        mapOf("name" to "Onion", "amount" to 1, "unit" to "pc", "note" to "finely chopped"),
        mapOf("name" to "Chopped tomatoes", "amount" to 2, "unit" to "can"),
        mapOf("name" to "Spaghetti", "amount" to 400, "unit" to "g", "section" to "To serve"),
    ),
    "steps" to listOf(
        mapOf("text" to "Brown the mince.", "minutes" to 10),
        mapOf("text" to "Add onion and tomatoes and simmer.", "minutes" to 35),
        mapOf("text" to "  "),
    ),
    *extra,
)

fun pngBytes(w: Int = 2400, h: Int = 1200): ByteArray {
    val img = BufferedImage(w, h, BufferedImage.TYPE_INT_RGB)
    return ByteArrayOutputStream().also { ImageIO.write(img, "png", it) }.toByteArray()
}

/** 1200 by 900, with "SECRET-PLACE" in its EXIF data. */
private fun webpBytes() = fixture("photo.webp")

private fun fixture(name: String) = checkNotNull(RecipeTest::class.java.getResourceAsStream("/fixtures/$name")).use { it.readBytes() }

private suspend fun HttpClient.tryUpload(bytes: ByteArray, name: String) = submitFormWithBinaryData("/api/photos", formData {
    append("file", bytes, Headers.build { append(HttpHeaders.ContentDisposition, "filename=\"$name\"") })
})

private suspend fun HttpClient.upload(bytes: ByteArray, name: String): PhotoDto = tryUpload(bytes, name).ensureOk().body()

class RecipeTest {
    @Test
    fun `create a recipe and it adds ingredients to the library`() = lekkerTest {
        val joe = signedIn()
        val r = joe.postJson<RecipeDetail>("/api/recipes", bolognese())
        assertEquals(60, r.totalMinutes)
        assertEquals(listOf("freezable", "pasta"), r.tags)
        assertEquals(4, r.ingredients.size)
        assertEquals(2, r.steps.size)
        assertEquals("To serve", r.ingredients.last().section)
        assertEquals("Joe", r.createdBy)

        val lib = joe.getJson<List<IngredientDto>>("/api/ingredients")
        assertEquals(4, lib.size)
        assertTrue(lib.all { it.usageCount == 1 })
        assertEquals("g", lib.first { it.name == "Beef mince" }.defaultUnit)
    }

    @Test
    fun `two recipes share an ingredient`() = lekkerTest {
        val joe = signedIn()
        joe.postJson<RecipeDetail>("/api/recipes", bolognese())
        val chilli = joe.postJson<RecipeDetail>("/api/recipes", obj(
            "name" to "Chilli",
            "ingredients" to listOf(mapOf("name" to "beef mince", "amount" to 500, "unit" to "g"), mapOf("name" to "Kidney beans")),
        ))
        val mince = joe.getJson<List<IngredientDto>>("/api/ingredients").single { it.name == "Beef mince" }
        assertEquals(2, mince.usageCount)
        assertEquals(mince.id, chilli.ingredients.first().ingredientId)

        // In use, so it can't be deleted.
        assertEquals(HttpStatusCode.Conflict, joe.delete("/api/ingredients/${mince.id}").status)
        assertEquals(listOf(TagCount("freezable", 1), TagCount("pasta", 1)), joe.getJson<List<TagCount>>("/api/recipe-tags"))
    }

    @Test
    fun `list what each recipe uses`() = lekkerTest {
        val joe = signedIn()
        val soup = joe.postJson<RecipeDetail>("/api/recipes", obj(
            "name" to "Leek soup",
            "ingredients" to listOf(
                mapOf("name" to "Leek"),
                mapOf("name" to "Cream", "optional" to true),
                mapOf("name" to "Butter"),
                mapOf("name" to "Leeks", "section" to "To serve"),
                mapOf("name" to "Butter", "optional" to true),
            ),
        ))
        joe.postJson<RecipeDetail>("/api/recipes", obj("name" to "Toast"))
        val ids = soup.ingredients.associate { it.name to it.ingredientId }
        assertEquals(
            listOf(RecipeUses(soup.id, listOf(ids.getValue("Leek"), ids.getValue("Butter")), listOf(ids.getValue("Cream")))),
            joe.getJson<List<RecipeUses>>("/api/recipe-ingredients"),
        )

        // Another household's recipes stay out of it.
        joe.postJson<MeResponse>("/api/households", mapOf("name" to "Parents"))
        assertEquals(emptyList(), joe.getJson<List<RecipeUses>>("/api/recipe-ingredients"))
    }

    @Test
    fun `download a recipe as a PDF, scaled`() = lekkerTest {
        val joe = signedIn()
        val photo = joe.submitFormWithBinaryData("/api/photos", formData {
            append("file", pngBytes(), Headers.build {
                append(HttpHeaders.ContentType, "image/png")
                append(HttpHeaders.ContentDisposition, "filename=\"a.png\"")
            })
        }).body<PhotoDto>()
        val r = joe.postJson<RecipeDetail>("/api/recipes", bolognese(
            "name" to "Crème <brûlée> & 1/2",
            "photoIds" to listOf(photo.id),
            "steps" to listOf(
                mapOf("text" to "Brown {{Beef mince|250 g}} with the {{Onion}}, **stirring**."),
                mapOf("text" to "Serve 🍝 with {{Spaghetti}}.", "minutes" to 75),
            ),
        ))

        val res = joe.get("/api/recipes/${r.id}/pdf?servings=8").ensureOk()
        assertEquals("application/pdf", res.headers[HttpHeaders.ContentType])
        assertTrue("filename*=utf-8''Cr%C3%A8me%20" in res.headers[HttpHeaders.ContentDisposition]!!, res.headers[HttpHeaders.ContentDisposition])
        val text = Loader.loadPDF(res.readRawBytes()).use { pdf ->
            assertEquals(1, pdf.getPage(0).resources.xObjectNames.count())
            PDFTextStripper().apply { sortByPosition = true }.getText(pdf)
        }.replace(Regex("\\s+"), " ")
        for (expected in listOf("Crème <brûlée> & 1/2", "Serves 8", "1000g Beef mince", "2 Onion, finely chopped", "4 cans", "To serve", "500g Beef mince with the 2 Onion, stirring.", "Serve with 800g Spaghetti.", "(1 h 15 min)")) {
            assertTrue(expected in text, "\"$expected\" should be in: $text")
        }

        assertEquals(HttpStatusCode.BadRequest, joe.get("/api/recipes/${r.id}/pdf?servings=0").status)
        joe.postJson<MeResponse>("/api/households", mapOf("name" to "Elsewhere"))
        assertEquals(HttpStatusCode.NotFound, joe.get("/api/recipes/${r.id}/pdf").status, "another household's recipe")
    }

    @Test
    fun `update replaces the recipe and delete removes it`() = lekkerTest {
        val joe = signedIn()
        val r = joe.postJson<RecipeDetail>("/api/recipes", bolognese())
        val updated = joe.putJson<RecipeDetail>("/api/recipes/${r.id}", obj(
            "name" to "Quick bolognese", "servings" to 2,
            "ingredients" to listOf(mapOf("ingredientId" to r.ingredients.first().ingredientId, "amount" to 250, "unit" to "g")),
            "steps" to listOf(mapOf("text" to "Cook it.")),
        ))
        assertEquals("Quick bolognese", updated.name)
        assertEquals(1, updated.ingredients.size)
        assertEquals(250.0, updated.ingredients.single().amount)
        assertEquals(1, joe.getJson<List<RecipeSummary>>("/api/recipes").size)

        joe.deleteOk("/api/recipes/${r.id}")
        assertEquals(0, joe.getJson<List<RecipeSummary>>("/api/recipes").size)
        assertEquals(HttpStatusCode.NotFound, joe.get("/api/recipes/${r.id}").status)
    }

    @Test
    fun `other households can't read recipes`() = lekkerTest {
        val joe = signedIn()
        val r = joe.postJson<RecipeDetail>("/api/recipes", bolognese())
        val invite = joe.postJson<app.lekker.household.Invite>("/api/household/invites")
        val sam = signedIn("sam@example.com", "Sam", inviteCode = invite.code)
        sam.postJson<app.lekker.auth.MeResponse>("/api/households", mapOf("name" to "Elsewhere"))
        assertEquals(HttpStatusCode.NotFound, sam.get("/api/recipes/${r.id}").status)
    }

    @Test
    fun `photos are resized and attached`() = lekkerTest {
        val joe = signedIn()
        val photo = joe.submitFormWithBinaryData("/api/photos", formData {
            append("file", pngBytes(), Headers.build {
                append(HttpHeaders.ContentType, "image/png")
                append(HttpHeaders.ContentDisposition, "filename=\"dinner.png\"")
            })
        }).ensureOk().body<PhotoDto>()

        val full = ImageIO.read(joe.get(photo.url).ensureOk().readRawBytes().inputStream())
        assertEquals(1600, full.width)
        val thumb = ImageIO.read(joe.get(photo.url + "?size=thumb").ensureOk().readRawBytes().inputStream())
        assertEquals(480, thumb.width)

        val r = joe.postJson<RecipeDetail>("/api/recipes", bolognese("photoIds" to listOf(photo.id)))
        assertEquals(listOf(photo.id), r.photoIds)
        assertEquals(photo.id, joe.getJson<List<RecipeSummary>>("/api/recipes").single().coverPhotoId)
    }

    @Test
    fun `webp photos are resized and lose what the camera wrote in them`() = lekkerTest {
        val joe = signedIn()
        assertTrue("SECRET-PLACE" in webpBytes().decodeToString())
        val photo = joe.submitFormWithBinaryData("/api/photos", formData {
            append("file", webpBytes(), Headers.build {
                append(HttpHeaders.ContentType, "image/webp")
                append(HttpHeaders.ContentDisposition, "filename=\"dinner.webp\"")
            })
        }).ensureOk().body<PhotoDto>()

        val full = joe.get(photo.url).ensureOk()
        assertEquals("image/jpeg", full.headers[HttpHeaders.ContentType])
        val bytes = full.readRawBytes()
        assertEquals(1200, ImageIO.read(bytes.inputStream()).width)
        assertFalse("SECRET-PLACE" in bytes.decodeToString())
        assertEquals(480, ImageIO.read(joe.get(photo.url + "?size=thumb").ensureOk().readRawBytes().inputStream()).width)
    }

    @Test
    fun `webp photos kept from before get a small version when it's asked for`() = lekkerTest {
        val joe = signedIn()
        val me = joe.getJson<MeResponse>("/api/me")
        val household = me.currentHouseholdId!!
        val folder = File(testConfig.dataDir, "photos/$household").apply { mkdirs() }
        suspend fun kept(name: String, bytes: ByteArray): Long {
            File(folder, name).writeBytes(bytes)
            File(folder, name.replace(".webp", ".thumb.jpg")).delete()
            return db { insertPhoto(household, me.id, name, "image/webp", null, null) }
        }

        val id = kept("kept.webp", webpBytes())
        repeat(2) {
            val thumb = joe.get("/api/photos/$id?size=thumb").ensureOk()
            assertEquals("image/jpeg", thumb.headers[HttpHeaders.ContentType])
            assertEquals(480, ImageIO.read(thumb.readRawBytes().inputStream()).width)
        }
        val full = joe.get("/api/photos/$id").ensureOk()
        assertEquals("image/webp", full.headers[HttpHeaders.ContentType])
        assertContentEquals(webpBytes(), full.readRawBytes())

        // One that can't be read is still sent, as it is.
        val broken = kept("broken.webp", webpBytes().copyOf(40))
        assertEquals("image/webp", joe.get("/api/photos/$broken?size=thumb").ensureOk().headers[HttpHeaders.ContentType])
    }

    /** The fixtures are 900 by 600 with a red top left corner. The camera was held on its side for all but the AVIF. */
    @Test
    fun `heic, avif and sideways photos become upright jpegs`() = lekkerTest {
        val joe = signedIn()
        for ((name, width, height) in listOf(Triple("sideways.heic", 600, 900), Triple("sideways.jpg", 600, 900), Triple("photo.avif", 900, 600))) {
            val photo = joe.upload(fixture(name), name)
            for (size in listOf("", "?size=thumb")) {
                val res = joe.get(photo.url + size).ensureOk()
                assertEquals("image/jpeg", res.headers[HttpHeaders.ContentType])
                val image = ImageIO.read(res.readRawBytes().inputStream())
                if (size == "") assertEquals(width to height, image.width to image.height, name)
                val corner = Color(image.getRGB(if (width < height) image.width - 10 else 10, 10))
                assertTrue(corner.red > 200 && corner.green < 60, "$name$size has $corner in the corner")
            }
            assertEquals(width to height, db { Photos.selectAll().where { Photos.id eq photo.id }.single().let { it[Photos.width] to it[Photos.height] } })
        }
    }

    @Test
    fun `heic photos kept from before are sent as jpegs`() = lekkerTest {
        val joe = signedIn()
        val me = joe.getJson<MeResponse>("/api/me")
        val folder = File(testConfig.dataDir, "photos/${me.currentHouseholdId}").apply { mkdirs() }
        File(folder, "old.heic").writeBytes(fixture("sideways.heic"))
        File(folder, "old.jpg").delete()
        val id = db { insertPhoto(me.currentHouseholdId!!, me.id, "old.heic", "image/heic", null, null) }
        val full = joe.get("/api/photos/$id").ensureOk()
        assertEquals("image/jpeg", full.headers[HttpHeaders.ContentType])
        assertEquals(600, ImageIO.read(full.readRawBytes().inputStream()).width)
    }

    @Test
    fun `a broken heic is refused`() = lekkerTest {
        val joe = signedIn()
        assertEquals(HttpStatusCode.BadRequest, joe.tryUpload(fixture("sideways.heic").copyOf(3000), "a.heic").status)
    }

    @Test
    fun `svg uploads are refused`() = lekkerTest {
        val joe = signedIn()
        val svg = """<svg xmlns="http://www.w3.org/2000/svg"><script>alert(1)</script></svg>""".toByteArray()
        val res = joe.submitFormWithBinaryData("/api/photos", formData {
            append("file", svg, Headers.build {
                append(HttpHeaders.ContentType, "image/svg+xml")
                append(HttpHeaders.ContentDisposition, "filename=\"x.svg\"")
            })
        })
        assertEquals(HttpStatusCode.BadRequest, res.status)
    }
}
