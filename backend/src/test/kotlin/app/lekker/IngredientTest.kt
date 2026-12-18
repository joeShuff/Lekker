package app.lekker

import app.lekker.ingredients.CategoryDto
import app.lekker.ingredients.IngredientDto
import app.lekker.ingredients.ParsedLineDto
import app.lekker.units.IngredientLineParser
import app.lekker.units.Units
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class IngredientTest {
    @Test
    fun `new household gets default aisles`() = lekkerTest {
        val joe = signedIn()
        val cats = joe.getJson<List<CategoryDto>>("/api/categories")
        assertEquals("Fruit & veg", cats.first().name)
        assertTrue(cats.size > 5)
    }

    @Test
    fun `create, rename and delete ingredients`() = lekkerTest {
        val joe = signedIn()
        val veg = joe.getJson<List<CategoryDto>>("/api/categories").first()
        val onion = joe.postJson<IngredientDto>(
            "/api/ingredients",
            obj("name" to "Onion", "pluralName" to "Onions", "categoryId" to veg.id, "defaultUnit" to "pc"),
        )
        assertEquals("Fruit & veg", onion.categoryName)

        val dupe = joe.post("/api/ingredients") {
            contentType(ContentType.Application.Json); setBody(mapOf("name" to "onion"))
        }
        assertEquals(HttpStatusCode.Conflict, dupe.status)

        val renamed = joe.putJson<IngredientDto>("/api/ingredients/${onion.id}", mapOf("name" to "Red onion"))
        assertEquals("Red onion", renamed.name)
        assertNull(renamed.categoryId)

        joe.deleteOk("/api/ingredients/${onion.id}")
        assertEquals(0, joe.getJson<List<IngredientDto>>("/api/ingredients").size)
    }

    @Test
    fun `households don't see each other's ingredients`() = lekkerTest {
        val joe = signedIn()
        joe.postJson<IngredientDto>("/api/ingredients", mapOf("name" to "Onion"))
        // Second household via open invite flow: Joe's partner makes their own household too.
        val invite = joe.postJson<app.lekker.household.Invite>("/api/household/invites")
        val sam = signedIn("sam@example.com", "Sam", inviteCode = invite.code)
        sam.useHousehold(sam.postJson<app.lekker.household.JoinedHousehold>("/api/households", mapOf("name" to "Sam's flat")).householdId)
        assertEquals(0, sam.getJson<List<IngredientDto>>("/api/ingredients").size)
    }

    @Test
    fun `parse endpoint links known ingredients`() = lekkerTest {
        val joe = signedIn()
        val garlic = joe.postJson<IngredientDto>("/api/ingredients", mapOf("name" to "Garlic"))
        val parsed = joe.postJson<List<ParsedLineDto>>(
            "/api/parse-ingredients",
            mapOf("lines" to listOf("3 cloves garlic, crushed", "", "200g spaghetti")),
        )
        assertEquals(2, parsed.size)
        assertEquals(garlic.id, parsed[0].ingredientId)
        assertNull(parsed[1].ingredientId)
    }

    @Test
    fun `line parser`() {
        fun p(s: String) = IngredientLineParser.parse(s).let { listOf(it.amount, it.unit, it.name, it.note) }
        assertEquals(listOf(500.0, "g", "beef mince", null), p("500g beef mince"))
        assertEquals(listOf(1.5, "tbsp", "olive oil", "plus extra"), p("1 1/2 tbsp olive oil, plus extra"))
        assertEquals(listOf(0.5, "tsp", "salt", null), p("½ tsp salt"))
        assertEquals(listOf(3.0, "clove", "garlic", "crushed"), p("3 cloves garlic, crushed"))
        assertEquals(listOf(2.0, "cup", "flour", null), p("2 cups of flour"))
        assertEquals(listOf(1.0, "can", "chopped tomatoes", "400g"), p("1 tin chopped tomatoes (400g)"))
        assertEquals(listOf(2.0, null, "onions", "finely chopped"), p("2 onions, finely chopped"))
        assertEquals(listOf(null, null, "Salt and pepper", null), p("Salt and pepper"))
        assertEquals(listOf(1.5, "l", "stock", null), p("1,5 l stock"))
        assertEquals(listOf(2.0, null, "garlic bread", null), p("2 garlic bread"))
        assertEquals(listOf(100.0, "ml", "double cream", null), p("100 ml double cream"))
        assertEquals(listOf(1.0, "tbsp", "sugar", null), p("1 T sugar"))
        assertEquals(listOf(1.0, "tsp", "sugar", null), p("1 t sugar"))
    }

    @Test
    fun `unit conversion`() {
        assertEquals(1000.0, Units.convert(1.0, "kg", "g"))
        assertEquals(3.0, Units.convert(1.0, "tbsp", "tsp"))
        assertNull(Units.convert(1.0, "g", "ml"))
        assertEquals("tbsp", Units.lookup("Tablespoons")?.code)
    }
}
