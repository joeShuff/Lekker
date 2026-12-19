package app.lekker

import app.lekker.auth.NewApiToken
import app.lekker.photos.PhotoDto
import app.lekker.plan.DayMeal
import app.lekker.plan.MealDto
import app.lekker.recipes.RecipeDetail
import io.ktor.client.call.body
import io.ktor.client.request.forms.formData
import io.ktor.client.request.forms.submitFormWithBinaryData
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.http.Headers
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** What Home Assistant's REST sensors read: one day's dinner, with an API key and a photo that loads without signing in. */
class HomeAssistantTest {
    @Test
    fun `a day's dinner with an API key`() = lekkerTest {
        val joe = signedIn()
        val photo = joe.submitFormWithBinaryData("/api/photos", formData {
            append("file", pngBytes(), Headers.build {
                append(HttpHeaders.ContentType, "image/png")
                append(HttpHeaders.ContentDisposition, "filename=\"dinner.png\"")
            })
        }).ensureOk().body<PhotoDto>()
        val bol = joe.postJson<RecipeDetail>("/api/recipes", bolognese("photoIds" to listOf(photo.id)))
        joe.postJson<MealDto>("/api/meal-plan", obj("date" to "2026-12-21", "slot" to "lunch", "title" to "Soup"))
        joe.postJson<MealDto>("/api/meal-plan", obj("date" to "2026-12-21", "recipeId" to bol.id))
        val key = joe.postJson<NewApiToken>("/api/tokens", mapOf("name" to "Home Assistant")).token

        val ha = newClient()
        val res = ha.get("/api/meal-plan/day?date=2026-12-21") { header("Authorization", "Bearer $key") }.ensureOk()
        val dinner = res.body<DayMeal>()
        assertEquals("Spaghetti bolognese", dinner.title)
        assertEquals(bol.id, dinner.recipeId)
        assertEquals(true, dinner.imageUrl!!.startsWith("http://localhost/api/photos/${photo.id}?"))
        assertEquals(HttpStatusCode.OK, ha.get(dinner.imageUrl!!).status)

        val lunch = ha.get("/api/meal-plan/day?date=2026-12-21&slot=lunch") { header("Authorization", "Bearer $key") }.ensureOk().body<DayMeal>()
        assertEquals("Soup", lunch.title)
        assertNull(lunch.imageUrl)

        val nothing = ha.get("/api/meal-plan/day?date=2026-12-22") { header("Authorization", "Bearer $key") }.ensureOk().body<DayMeal>()
        assertNull(nothing.title)

        // Without the key, or with a doctored link, nothing comes back.
        assertEquals(HttpStatusCode.Unauthorized, ha.get("/api/meal-plan/day?date=2026-12-21").status)
        assertEquals(HttpStatusCode.Unauthorized, ha.get("/api/meal-plan/day?date=2026-12-21") { header("Authorization", "Bearer nope") }.status)
        assertEquals(HttpStatusCode.NotFound, ha.get(dinner.imageUrl!!.dropLast(2) + "00").status)
        assertEquals(HttpStatusCode.Unauthorized, ha.get("/api/photos/${photo.id}").status)
    }
}
