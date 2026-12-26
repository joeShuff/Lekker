package app.lekker

import app.lekker.auth.MeResponse
import app.lekker.household.Invite
import app.lekker.plan.MealDto
import app.lekker.plan.PlannedIngredient
import app.lekker.recipes.MadeFrom
import app.lekker.recipes.RecipeDetail
import app.lekker.recipes.RecipeIngredientInput
import app.lekker.recipes.RecipeInput
import app.lekker.recipes.RecipeUses
import app.lekker.recipes.keepingLinks
import app.lekker.stock.LocationDto
import app.lekker.stock.StockItemDto
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.http.HttpStatusCode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** A recipe as an ingredient of another: buy the pack, or make it. */
class RecipeInRecipeTest {
    private fun roux(vararg extra: Map<String, Any?>) = obj(
        "name" to "Curry roux", "servings" to 8,
        "ingredients" to listOf(mapOf("name" to "Butter", "amount" to 100, "unit" to "g"), mapOf("name" to "Onion", "amount" to 2)) + extra,
    )

    private fun curry(rouxId: Long?, servings: Any? = 4) = obj(
        "name" to "Katsu curry", "servings" to 4,
        "ingredients" to listOf(
            mapOf("name" to "Onion", "amount" to 1),
            mapOf("name" to "Roux block", "amount" to 1, "unit" to "pack", "madeFrom" to rouxId?.let { mapOf("recipeId" to it, "servings" to servings) }),
        ),
    )

    private suspend fun HttpClient.shop(recipeId: Long, query: String = "") =
        getJson<List<PlannedIngredient>>("/api/meal-plan/recipe-ingredients?recipeId=$recipeId$query")

    private fun List<PlannedIngredient>.amounts() = associate { it.name to it.amount }

    @Test
    fun `buy it or make it`() = lekkerTest {
        val joe = signedIn()
        val roux = joe.postJson<RecipeDetail>("/api/recipes", roux())
        val curry = joe.postJson<RecipeDetail>("/api/recipes", curry(roux.id))
        assertEquals(MadeFrom(roux.id, "Curry roux", 4.0), curry.ingredients[1].madeFrom)
        // Without a number of servings, it takes all of the recipe.
        assertEquals(8.0, joe.putJson<RecipeDetail>("/api/recipes/${curry.id}", curry(roux.id, null)).ingredients[1].madeFrom?.servings)
        joe.putJson<RecipeDetail>("/api/recipes/${curry.id}", curry(roux.id))

        val buying = joe.shop(curry.id)
        assertEquals(mapOf<String, Double?>("Onion" to 1.0, "Roux block" to 1.0), buying.amounts())
        assertEquals(roux.id, buying[1].madeFrom?.recipeId)
        assertTrue(buying.none { it.making })

        // Two servings of curry take two of the roux's eight, and its onion joins the curry's.
        val making = joe.shop(curry.id, "&servings=2&make=${roux.id}")
        assertEquals(mapOf<String, Double?>("Onion" to 1.0, "Roux block" to 0.5, "Butter" to 25.0), making.amounts())
        assertEquals(listOf("Roux block"), making.filter { it.making }.map { it.name })
        assertEquals(2.0, making.single { it.making }.madeFrom?.servings)
        assertEquals(listOf("Katsu curry", "Curry roux"), making.first().recipes)
        assertEquals(listOf(roux.id), making.single { it.name == "Butter" }.recipeIds)

        // The plan works the same way.
        joe.postJson<MealDto>("/api/meal-plan", obj("date" to "2026-12-21", "recipeId" to curry.id, "servings" to 8))
        val plan = "/api/meal-plan/ingredients?from=2026-12-21&to=2026-12-27"
        assertEquals(mapOf<String, Double?>("Onion" to 2.0, "Roux block" to 2.0), joe.getJson<List<PlannedIngredient>>(plan).amounts())
        assertEquals(
            mapOf<String, Double?>("Onion" to 4.0, "Roux block" to 2.0, "Butter" to 100.0),
            joe.getJson<List<PlannedIngredient>>("$plan&make=${roux.id}").amounts(),
        )

        assertEquals(HttpStatusCode.BadRequest, joe.get("$plan&make=x").status)
        assertEquals(HttpStatusCode.NotFound, joe.get("/api/meal-plan/recipe-ingredients?recipeId=999").status)
        assertEquals(HttpStatusCode.BadRequest, joe.get("/api/meal-plan/recipe-ingredients?recipeId=${curry.id}&servings=0").status)
    }

    @Test
    fun `a recipe in a recipe in a recipe`() = lekkerTest {
        val joe = signedIn()
        val spice = joe.postJson<RecipeDetail>("/api/recipes", obj(
            "name" to "Curry powder", "servings" to 2, "ingredients" to listOf(mapOf("name" to "Turmeric", "amount" to 4, "unit" to "tsp")),
        ))
        val roux = joe.postJson<RecipeDetail>("/api/recipes", roux(mapOf("name" to "Curry powder", "madeFrom" to mapOf("recipeId" to spice.id, "servings" to 1))))
        val curry = joe.postJson<RecipeDetail>("/api/recipes", curry(roux.id))

        assertTrue("Turmeric" !in joe.shop(curry.id, "&make=${roux.id}").amounts())
        // Making the spice mix does nothing while the roux is bought.
        assertEquals(joe.shop(curry.id), joe.shop(curry.id, "&make=${spice.id}"))
        // Half the roux takes half a serving of the powder, a quarter of what it makes.
        assertEquals(1.0, joe.shop(curry.id, "&make=${roux.id},${spice.id}").amounts()["Turmeric"])

        // No going round in circles.
        val loop = obj("name" to "Curry powder", "servings" to 2, "ingredients" to listOf(mapOf("name" to "Leftover curry", "madeFrom" to mapOf("recipeId" to curry.id))))
        assertEquals(HttpStatusCode.BadRequest, joe.put("/api/recipes/${spice.id}") { jsonBody(loop) }.status)
        assertEquals(HttpStatusCode.BadRequest, joe.put("/api/recipes/${curry.id}") { jsonBody(curry(curry.id)) }.status)
        assertEquals(HttpStatusCode.BadRequest, joe.post("/api/recipes") { jsonBody(curry(roux.id, 0)) }.status)
    }

    @Test
    fun `shopping for the plan says which meals an ingredient is for, even inside another recipe`() = lekkerTest {
        val joe = signedIn()
        val roux = joe.postJson<RecipeDetail>("/api/recipes", roux())
        val curry = joe.postJson<RecipeDetail>("/api/recipes", curry(roux.id))
        val today = java.time.LocalDate.now()
        val meal = joe.postJson<app.lekker.plan.MealDto>("/api/meal-plan", obj("date" to "$today", "slot" to "dinner", "recipeId" to curry.id))
        val needed = joe.getJson<List<PlannedIngredient>>("/api/meal-plan/ingredients?from=$today&to=$today&make=${roux.id}")
        val butter = needed.single { it.ingredientId == roux.ingredients.first().ingredientId }
        assertEquals(listOf(roux.id), butter.recipeIds)
        assertTrue(needed.all { it.mealIds == listOf(meal.id) })
    }

    @Test
    fun `what it takes to make an ingredient finds the recipe`() = lekkerTest {
        val joe = signedIn()
        val roux = joe.postJson<RecipeDetail>("/api/recipes", roux())
        val curry = joe.postJson<RecipeDetail>("/api/recipes", curry(roux.id))
        val (onion, block) = curry.ingredients.map { it.ingredientId }
        val butter = roux.ingredients.first().ingredientId
        assertEquals(
            setOf(RecipeUses(roux.id, listOf(butter, onion)), RecipeUses(curry.id, listOf(onion, block), listOf(butter), forMaking = listOf(butter))),
            joe.getJson<List<RecipeUses>>("/api/recipe-ingredients").toSet(),
        )
    }

    @Test
    fun `only your own recipes, and deleting one leaves a plain ingredient`() = lekkerTest {
        val joe = signedIn()
        val roux = joe.postJson<RecipeDetail>("/api/recipes", roux())
        val curry = joe.postJson<RecipeDetail>("/api/recipes", curry(roux.id))

        val sam = signedIn("sam@example.com", "Sam", inviteCode = joe.postJson<Invite>("/api/household/invites").code)
        sam.postJson<MeResponse>("/api/households", mapOf("name" to "Elsewhere"))
        assertEquals(HttpStatusCode.BadRequest, sam.post("/api/recipes") { jsonBody(curry(roux.id)) }.status)
        assertEquals(HttpStatusCode.NotFound, sam.get("/api/meal-plan/recipe-ingredients?recipeId=${curry.id}").status)
        val samsCurry = sam.postJson<RecipeDetail>("/api/recipes", curry(null))
        assertEquals(sam.shop(samsCurry.id), sam.shop(samsCurry.id, "&make=${roux.id}"))

        val freezer = joe.getJson<List<LocationDto>>("/api/storage").first()
        joe.postJson<StockItemDto>("/api/stock", obj(
            "locationId" to freezer.id, "name" to "Roux", "ingredientId" to curry.ingredients[1].ingredientId, "quantity" to 1,
        ))
        assertEquals(listOf("Roux block"), joe.shop(curry.id).filter { it.inStock }.map { it.name })

        // A batch of the roux itself counts too.
        val batch = joe.getJson<List<StockItemDto>>("/api/stock").single()
        joe.deleteOk("/api/stock/${batch.id}")
        assertTrue(joe.shop(curry.id).none { it.inStock })
        joe.postJson<StockItemDto>("/api/stock", obj("locationId" to freezer.id, "recipeId" to roux.id, "quantity" to 4))
        assertEquals(listOf("Roux block"), joe.shop(curry.id).filter { it.inStock }.map { it.name })

        joe.deleteOk("/api/recipes/${roux.id}")
        val after = joe.getJson<RecipeDetail>("/api/recipes/${curry.id}").ingredients[1]
        assertEquals("Roux block", after.name)
        assertNull(after.madeFrom)
    }

    @Test
    fun `a new version from an import keeps the links`() = lekkerTest {
        val joe = signedIn()
        val roux = joe.postJson<RecipeDetail>("/api/recipes", roux())
        val curry = joe.postJson<RecipeDetail>("/api/recipes", curry(roux.id))
        val imported = RecipeInput("Katsu curry", ingredients = listOf(RecipeIngredientInput(name = "roux block"), RecipeIngredientInput(name = "Rice")))
        assertEquals(listOf(roux.id, null), imported.keepingLinks(curry).ingredients.map { it.madeFrom?.recipeId })
    }
}
