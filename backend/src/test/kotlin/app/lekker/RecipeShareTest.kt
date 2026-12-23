package app.lekker

import app.lekker.photos.PhotoDto
import app.lekker.recipes.RecipeDetail
import app.lekker.recipes.RecipeShare
import app.lekker.recipes.SharedRecipe
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.delete
import io.ktor.client.request.forms.formData
import io.ktor.client.request.forms.submitFormWithBinaryData
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.statement.bodyAsText
import io.ktor.http.Headers
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import kotlinx.serialization.json.jsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull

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
        assertEquals(
            setOf("name", "servings", "prepMinutes", "cookMinutes", "totalMinutes", "notes", "photoIds", "ingredients", "steps", "unitSystem"),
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
        assertEquals(HttpStatusCode.NotFound, sam.delete("/api/recipes/${r.id}/share").status)
        newClient().get("/api/shared/$token").ensureOk()
    }
}
