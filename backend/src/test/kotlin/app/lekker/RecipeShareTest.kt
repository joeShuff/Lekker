package app.lekker

import app.lekker.core.ApiError
import app.lekker.photos.PhotoDto
import app.lekker.core.GuessLimit
import app.lekker.recipes.RecipeDetail
import app.lekker.recipes.RecipeShare
import app.lekker.recipes.SharedComment
import app.lekker.recipes.SharedRecipe
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.delete
import io.ktor.client.request.forms.formData
import io.ktor.client.request.forms.submitFormWithBinaryData
import io.ktor.client.request.get
import io.ktor.client.request.patch
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.statement.bodyAsText
import io.ktor.client.statement.readRawBytes
import io.ktor.http.Headers
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import kotlinx.serialization.json.jsonObject
import org.apache.pdfbox.Loader
import org.apache.pdfbox.text.PDFTextStripper
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RecipeShareTest {
    private suspend fun HttpClient.photo(): Long = submitFormWithBinaryData("/api/photos", formData {
        append("file", pngBytes(20, 10), Headers.build {
            append(HttpHeaders.ContentType, "image/png")
            append(HttpHeaders.ContentDisposition, "filename=\"dinner.png\"")
        })
    }).ensureOk().body<PhotoDto>().id

    @Test
    fun `anyone with the link can read the recipe, and only what's meant to be public`() = lekkerTest {
        val joe = signedIn()
        val r = joe.postJson<RecipeDetail>("/api/recipes", bolognese("notes" to "Better the next day"))
        assertNull(joe.getJson<RecipeShare>("/api/recipes/${r.id}/share").token)
        val token = joe.postJson<RecipeShare>("/api/recipes/${r.id}/share").token!!

        val stranger = newClient()
        val res = stranger.get("/api/shared/$token").ensureOk()
        assertEquals("noindex", res.headers["X-Robots-Tag"])
        assertEquals("no-store", res.headers[HttpHeaders.CacheControl])
        val shared = res.body<SharedRecipe>()
        assertEquals("Spaghetti bolognese", shared.name)
        assertEquals(4, shared.ingredients.size)
        assertEquals("Better the next day", shared.notes)
        assertEquals("metric", shared.unitSystem)
        assertEquals("celsius", shared.ovenScale)
        assertEquals(
            setOf("name", "servings", "prepMinutes", "cookMinutes", "totalMinutes", "notes", "photoIds", "ingredients", "steps", "allowPdf", "unitSystem", "ovenScale"),
            json.parseToJsonElement(res.bodyAsText()).jsonObject.keys,
        )

        // The link gives nothing else away.
        assertEquals(HttpStatusCode.Unauthorized, stranger.get("/api/recipes/${r.id}").status)
        assertEquals(HttpStatusCode.Unauthorized, stranger.get("/api/recipes/${r.id}/share").status)
        assertEquals(HttpStatusCode.NotFound, stranger.put("/api/shared/$token") { jsonBody(bolognese()) }.status)
        assertEquals(HttpStatusCode.NotFound, stranger.delete("/api/shared/$token").status)
    }

    @Test
    fun `sharing again keeps the link, and stopping ends it for good`() = lekkerTest {
        val joe = signedIn()
        val r = joe.postJson<RecipeDetail>("/api/recipes", bolognese())
        val token = joe.postJson<RecipeShare>("/api/recipes/${r.id}/share").token
        assertEquals(token, joe.postJson<RecipeShare>("/api/recipes/${r.id}/share").token)
        assertEquals(token, joe.getJson<RecipeShare>("/api/recipes/${r.id}/share").token)

        joe.deleteOk("/api/recipes/${r.id}/share")
        assertEquals(HttpStatusCode.NotFound, newClient().get("/api/shared/$token").status)
        val next = joe.postJson<RecipeShare>("/api/recipes/${r.id}/share").token
        assertNotEquals(token, next)

        joe.deleteOk("/api/recipes/${r.id}")
        assertEquals(HttpStatusCode.NotFound, newClient().get("/api/shared/$next").status)
    }

    @Test
    fun `a link opens the recipe's own photos and no others`() = lekkerTest {
        val joe = signedIn()
        val (cover, step, other) = List(3) { joe.photo() }
        val r = joe.postJson<RecipeDetail>("/api/recipes", bolognese(
            "photoIds" to listOf(cover),
            "steps" to listOf(mapOf("text" to "Brown the mince.", "photoId" to step)),
        ))
        val token = joe.postJson<RecipeShare>("/api/recipes/${r.id}/share").token
        val stranger = newClient()
        assertEquals("image/jpeg", stranger.get("/api/shared/$token/photos/$cover").ensureOk().headers[HttpHeaders.ContentType])
        stranger.get("/api/shared/$token/photos/$step?size=thumb").ensureOk()
        assertEquals(HttpStatusCode.NotFound, stranger.get("/api/shared/$token/photos/$other").status)
        assertEquals(HttpStatusCode.NotFound, stranger.get("/api/shared/wrong/photos/$cover").status)
        assertEquals(HttpStatusCode.Unauthorized, stranger.get("/api/photos/$cover").status)
    }

    @Test
    fun `only the household can share its recipe or stop sharing it`() = lekkerTest {
        val joe = signedIn()
        val r = joe.postJson<RecipeDetail>("/api/recipes", bolognese())
        val token = joe.postJson<RecipeShare>("/api/recipes/${r.id}/share").token
        val invite = joe.postJson<app.lekker.household.Invite>("/api/household/invites")
        val sam = signedIn("sam@example.com", "Sam", inviteCode = invite.code)
        sam.postJson<app.lekker.auth.MeResponse>("/api/households", mapOf("name" to "Elsewhere"))
        assertEquals(HttpStatusCode.NotFound, sam.get("/api/recipes/${r.id}/share").status)
        assertEquals(HttpStatusCode.NotFound, sam.post("/api/recipes/${r.id}/share").status)
        assertEquals(HttpStatusCode.NotFound, sam.patch("/api/recipes/${r.id}/share") { jsonBody(obj("password" to "mine now")) }.status)
        assertEquals(HttpStatusCode.NotFound, sam.delete("/api/recipes/${r.id}/share").status)
        newClient().get("/api/shared/$token").ensureOk()
    }

    @Test
    fun `the link stays the same and shows the recipe as it is now`() = lekkerTest {
        val joe = signedIn()
        val r = joe.postJson<RecipeDetail>("/api/recipes", bolognese())
        val token = joe.postJson<RecipeShare>("/api/recipes/${r.id}/share").token
        val stranger = newClient()
        assertEquals("Spaghetti bolognese", stranger.getJson<SharedRecipe>("/api/shared/$token").name)

        joe.putJson<RecipeDetail>("/api/recipes/${r.id}", obj(
            "name" to "Quick bolognese", "servings" to 2,
            "ingredients" to listOf(mapOf("name" to "Beef mince", "amount" to 250, "unit" to "g")),
            "steps" to listOf(mapOf("text" to "Cook it.")),
        ))
        val now = stranger.getJson<SharedRecipe>("/api/shared/$token")
        assertEquals("Quick bolognese", now.name)
        assertEquals(250.0, now.ingredients.single().amount)
        assertEquals("Cook it.", now.steps.single().text)
        assertEquals(token, joe.getJson<RecipeShare>("/api/recipes/${r.id}/share").token)
    }

    @Test
    fun `notes and comments show only when the share says so`() = lekkerTest {
        val joe = signedIn()
        val r = joe.postJson<RecipeDetail>("/api/recipes", bolognese("notes" to "Better the next day"))
        val today = java.time.LocalDate.now().toString()
        val meal = joe.postJson<app.lekker.plan.MealDto>("/api/meal-plan", obj("date" to today, "slot" to "dinner", "recipeId" to r.id, "done" to true))
        val (plate, elsewhere) = List(2) { joe.photo() }
        joe.patchJson<app.lekker.plan.MealDto>("/api/meal-plan/${meal.id}", obj("comment" to "Too salty", "photoIds" to listOf(plate)))
        val takeaway = joe.postJson<app.lekker.plan.MealDto>("/api/meal-plan", obj("date" to today, "slot" to "lunch", "title" to "Takeaway", "done" to true))
        joe.patchJson<app.lekker.plan.MealDto>("/api/meal-plan/${takeaway.id}", obj("comment" to "Greasy", "photoIds" to listOf(elsewhere)))
        val token = joe.postJson<RecipeShare>("/api/recipes/${r.id}/share").token
        val stranger = newClient()
        assertNull(stranger.getJson<SharedRecipe>("/api/shared/$token").comments)
        assertEquals(HttpStatusCode.NotFound, stranger.get("/api/shared/$token/photos/$plate").status)

        val changed = joe.patchJson<RecipeShare>("/api/recipes/${r.id}/share", obj("showComments" to true, "showNotes" to false))
        assertEquals(RecipeShare(token, hasPassword = false, showNotes = false, showComments = true), changed)
        val shared = stranger.getJson<SharedRecipe>("/api/shared/$token")
        assertEquals(listOf(SharedComment(today, "Too salty", listOf(plate))), shared.comments)
        stranger.get("/api/shared/$token/photos/$plate?size=thumb").ensureOk()
        assertEquals(HttpStatusCode.NotFound, stranger.get("/api/shared/$token/photos/$elsewhere").status, "another meal's photo")
        assertNull(shared.notes)
        joe.patchJson<RecipeShare>("/api/recipes/${r.id}/share", obj())
    }

    @Test
    fun `a password keeps out everyone without it, and changing it locks the link again`() = lekkerTest {
        val joe = signedIn()
        val cover = joe.photo()
        val r = joe.postJson<RecipeDetail>("/api/recipes", bolognese("photoIds" to listOf(cover)))
        val settings = "/api/recipes/${r.id}/share"
        val link = "/api/shared/${joe.postJson<RecipeShare>(settings).token}"
        assertEquals(HttpStatusCode.BadRequest, joe.patch(settings) { jsonBody(obj("password" to "abc")) }.status)
        assertEquals(HttpStatusCode.BadRequest, joe.patch(settings) { jsonBody(obj("password" to "x".repeat(73))) }.status)
        assertTrue(joe.patchJson<RecipeShare>(settings, obj("password" to "saffron")).hasPassword)

        val friend = newClient()
        val locked = friend.get(link)
        assertEquals(HttpStatusCode.Unauthorized, locked.status)
        assertFalse("bolognese" in locked.bodyAsText())
        assertEquals(HttpStatusCode.Unauthorized, friend.get("$link/photos/$cover").status)
        assertEquals(HttpStatusCode.Forbidden, friend.post("$link/unlock") { jsonBody(obj("password" to "paprika")) }.status)
        assertEquals(HttpStatusCode.Forbidden, friend.post("$link/unlock") { jsonBody(obj("password" to "x".repeat(100))) }.status)
        assertEquals(HttpStatusCode.Unauthorized, friend.get(link).status)

        friend.post("$link/unlock") { jsonBody(obj("password" to "saffron")) }.ensureOk()
        assertEquals("Spaghetti bolognese", friend.getJson<SharedRecipe>(link).name)
        friend.get("$link/photos/$cover").ensureOk()
        assertEquals(HttpStatusCode.Unauthorized, newClient().get(link).status)

        // Other settings leave the password alone; a new password needs entering again.
        joe.patchJson<RecipeShare>(settings, obj("showNotes" to false))
        friend.get(link).ensureOk()
        joe.patchJson<RecipeShare>(settings, obj("password" to "turmeric"))
        assertEquals(HttpStatusCode.Unauthorized, friend.get(link).status)

        assertFalse(joe.patchJson<RecipeShare>(settings, obj("password" to "")).hasPassword)
        newClient().get(link).ensureOk()
    }

    @Test
    fun `visitors can download the PDF unless the share says not to`() = lekkerTest {
        val joe = signedIn()
        val r = joe.postJson<RecipeDetail>("/api/recipes", bolognese("notes" to "Better the next day"))
        val settings = "/api/recipes/${r.id}/share"
        val link = "/api/shared/${joe.postJson<RecipeShare>(settings).token}"
        val stranger = newClient()
        suspend fun text(): String {
            val res = stranger.get("$link/pdf?servings=8").ensureOk()
            assertEquals("application/pdf", res.headers[HttpHeaders.ContentType])
            return Loader.loadPDF(res.readRawBytes()).use { PDFTextStripper().getText(it) }
        }
        text().let {
            assertTrue("Serves 8" in it && "1000g" in it, it)
            assertTrue("Better the next day" in it, it)
        }
        joe.patchJson<RecipeShare>(settings, obj("showNotes" to false))
        text().let { assertFalse("Better the next day" in it, it) }

        joe.patchJson<RecipeShare>(settings, obj("password" to "saffron"))
        assertEquals(HttpStatusCode.Unauthorized, stranger.get("$link/pdf").status)
        joe.patchJson<RecipeShare>(settings, obj("password" to "", "allowPdf" to false))
        assertEquals(HttpStatusCode.NotFound, stranger.get("$link/pdf").status)
        assertFalse(stranger.getJson<SharedRecipe>(link).allowPdf)
        joe.get("/api/recipes/${r.id}/pdf").ensureOk()
    }

    @Test
    fun `password guesses run out`() {
        var time = 0L
        val limit = GuessLimit(max = 2, windowMillis = 1000) { time }
        repeat(2) { limit.check("a") }
        assertEquals(HttpStatusCode.TooManyRequests, assertFailsWith<ApiError> { limit.check("a") }.status)
        limit.check("b")
        time = 1000
        limit.check("a")
    }
}
