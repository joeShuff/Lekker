package app.lekker

import app.lekker.auth.MeResponse
import app.lekker.menus.MenuDto
import app.lekker.plan.MealDto
import app.lekker.plan.MenuDays
import app.lekker.plan.PlannedIngredient
import app.lekker.recipes.RecipeDetail
import app.lekker.recipes.RecipeSummary
import io.ktor.client.HttpClient
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.http.HttpStatusCode
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MenuTest {
    private suspend fun HttpClient.recipe(name: String, servings: Int, rice: Int = 100) = postJson<RecipeDetail>("/api/recipes", obj(
        "name" to name, "servings" to servings, "ingredients" to listOf(mapOf("name" to "Rice", "amount" to rice, "unit" to "g")),
    )).id

    private suspend fun HttpClient.curryNight(korma: Long, naan: Long) = postJson<MenuDto>("/api/menus", obj(
        "name" to " Curry night ", "people" to 6,
        "dishes" to listOf(mapOf("recipeId" to korma, "servings" to 4), mapOf("recipeId" to naan, "servings" to 6)),
    ))

    private suspend fun HttpClient.week() = getJson<List<MealDto>>("/api/meal-plan?from=2027-01-01&to=2027-01-31")

    @Test
    fun `plan a menu, scaled and shopped for as one meal`() = lekkerTest {
        val joe = signedIn()
        val korma = joe.recipe("Korma", 4)
        val naan = joe.recipe("Naan", 6)
        val menu = joe.curryNight(korma, naan)
        assertEquals("Curry night", menu.name)
        assertEquals(listOf(korma, naan), menu.dishes.map { it.recipeId })
        assertEquals(200.0, joe.getJson<List<PlannedIngredient>>("/api/menus/${menu.id}/ingredients").single().amount)

        val dishes = joe.postJson<List<MealDto>>("/api/menus/${menu.id}/plan", obj("date" to "2027-01-02", "people" to 9))
        assertEquals(listOf("Korma" to 6, "Naan" to 9), dishes.map { it.title to it.servings })
        assertEquals(1, dishes.map { it.menu }.distinct().size)
        assertEquals(menu.id, dishes.first().menu?.menuId)
        assertEquals(9, dishes.first().menu?.people)
        assertEquals(300.0, joe.getJson<List<PlannedIngredient>>("/api/meal-plan/ingredients?from=2027-01-01&to=2027-01-07").single().amount)

        // One dish can be left out this time.
        val without = joe.postJson<List<MealDto>>("/api/menus/${menu.id}/plan", obj("date" to "2027-01-09", "skipRecipes" to listOf(naan)))
        assertEquals(listOf("Korma" to 4), without.map { it.title to it.servings })
        assertEquals(HttpStatusCode.BadRequest, joe.post("/api/menus/${menu.id}/plan") { jsonBody(obj("date" to "2027-01-09", "skipRecipes" to listOf(korma, naan))) }.status)
        assertEquals(3, joe.week().size)
    }

    @Test
    fun `a planned menu moves, scales and goes as one`() = lekkerTest {
        val joe = signedIn()
        val menu = joe.curryNight(joe.recipe("Korma", 4), joe.recipe("Naan", 6))
        val planned = joe.postJson<List<MealDto>>("/api/menus/${menu.id}/plan", obj("date" to "2027-01-02")).first().menu!!.id
        joe.postJson<MealDto>("/api/meal-plan", obj("date" to "2027-01-05", "title" to "Pizza"))

        joe.postJson<List<MealDto>>("/api/meal-plan/menus/$planned/move", obj("date" to "2027-01-05", "swap" to true))
        assertEquals(mapOf("Pizza" to "2027-01-02", "Korma" to "2027-01-05", "Naan" to "2027-01-05"), joe.week().associate { it.title to it.date })

        val changed = joe.patchJson<List<MealDto>>("/api/meal-plan/menus/$planned", obj("people" to 3, "slot" to "lunch"))
        assertEquals(listOf(2, 3), changed.map { it.servings })
        assertEquals(setOf("lunch"), changed.map { it.slot }.toSet())
        assertTrue(joe.postJson<List<MealDto>>("/api/meal-plan/menus/$planned/done", obj("done" to true)).all { it.done })

        joe.deleteOk("/api/meal-plan/menus/$planned")
        assertEquals(listOf("Pizza"), joe.week().map { it.title })

        // Another household can't reach them.
        val again = joe.postJson<List<MealDto>>("/api/menus/${menu.id}/plan", obj("date" to "2027-01-02")).first().menu!!.id
        joe.postJson<MeResponse>("/api/households", obj("name" to "Other"))
        assertEquals(0, joe.getJson<List<MenuDto>>("/api/menus").size)
        assertEquals(HttpStatusCode.NotFound, joe.get("/api/menus/${menu.id}/ingredients").status)
        assertEquals(HttpStatusCode.NotFound, joe.delete("/api/meal-plan/menus/$again").status)
        assertEquals(HttpStatusCode.NotFound, joe.delete("/api/menus/${menu.id}").status)
    }

    @Test
    fun `an ingredient of a menu can be made instead of bought`() = lekkerTest {
        val joe = signedIn()
        val roux = joe.recipe("Curry roux", 4)
        val curry = joe.postJson<RecipeDetail>("/api/recipes", obj(
            "name" to "Curry", "servings" to 4,
            "ingredients" to listOf(mapOf("name" to "Roux block", "amount" to 1, "madeFrom" to mapOf("recipeId" to roux, "servings" to 4))),
        )).id
        val menu = joe.postJson<MenuDto>("/api/menus", obj("name" to "Curry night", "people" to 8, "dishes" to listOf(mapOf("recipeId" to curry, "servings" to 8))))

        suspend fun needed(make: String) = joe.getJson<List<PlannedIngredient>>("/api/menus/${menu.id}/ingredients$make").map { Triple(it.name, it.amount, it.making) }
        assertEquals(listOf(Triple("Roux block", 2.0, false)), needed(""))
        assertEquals(setOf(Triple("Roux block", 2.0, true), Triple("Rice", 200.0, false)), needed("?make=$roux").toSet())
    }

    @Test
    fun `a dish moved to another meal leaves its menu`() = lekkerTest {
        val joe = signedIn()
        val menu = joe.curryNight(joe.recipe("Korma", 4), joe.recipe("Naan", 6))
        val (korma, naan) = joe.postJson<List<MealDto>>("/api/menus/${menu.id}/plan", obj("date" to "2027-01-02"))
        assertNotNull(joe.patchJson<MealDto>("/api/meal-plan/${korma.id}", obj("date" to korma.date, "servings" to 5)).menu)
        assertNull(joe.postJson<MealDto>("/api/meal-plan/${korma.id}/move", obj("date" to "2027-01-03")).menu)
        assertNull(joe.patchJson<MealDto>("/api/meal-plan/${naan.id}", obj("slot" to "lunch")).menu)
        // Nothing is left of the menu there.
        assertEquals(HttpStatusCode.NotFound, joe.delete("/api/meal-plan/menus/${naan.menu!!.id}").status)
    }

    @Test
    fun `save meals already on the plan as a menu`() = lekkerTest {
        val joe = signedIn()
        val today = LocalDate.now()
        val sprouts = joe.recipe("Sprouts", 4)
        val ham = joe.recipe("Ham", 8)
        val pies = joe.recipe("Mince pies", 12)
        suspend fun plan(recipe: Long, date: LocalDate) = joe.postJson<MealDto>("/api/meal-plan", obj("date" to date.toString(), "recipeId" to recipe)).id
        val meals = listOf(plan(sprouts, today.plusDays(1)), plan(ham, today.plusDays(1)))
        val other = plan(ham, today.plusDays(2))
        fun input(from: List<Long>) = obj(
            "name" to "Christmas dinner", "people" to 6, "fromMeals" to from,
            "dishes" to listOf(mapOf("recipeId" to sprouts, "servings" to 4), mapOf("recipeId" to ham, "servings" to 8), mapOf("recipeId" to pies, "servings" to 12)),
        )
        assertEquals(HttpStatusCode.BadRequest, joe.post("/api/menus") { jsonBody(input(meals + other)) }.status)
        assertEquals(0, joe.getJson<List<MenuDto>>("/api/menus").size)

        val menu = joe.postJson<MenuDto>("/api/menus", input(meals))
        val week = joe.getJson<List<MealDto>>("/api/meal-plan?from=$today&to=${today.plusDays(7)}")
        // The pies weren't planned yet, so they join the others.
        assertEquals(listOf("Sprouts" to menu.id, "Ham" to menu.id, "Mince pies" to menu.id, "Ham" to null), week.map { it.title to it.menu?.menuId })
        assertEquals(listOf(MenuDays(menu.id, null, today.plusDays(1).toString())), joe.getJson<List<MenuDays>>("/api/meal-plan/menu-days"))
        joe.postJson<List<MealDto>>("/api/menus/${menu.id}/plan", obj("date" to today.minusDays(300).toString()))
        assertEquals(today.minusDays(300).toString(), joe.getJson<List<MenuDays>>("/api/meal-plan/menu-days").single().lastEaten)
    }

    @Test
    fun `menus and recipes are deleted separately`() = lekkerTest {
        val joe = signedIn()
        val korma = joe.recipe("Korma", 4)
        val naan = joe.recipe("Naan", 6)
        val menu = joe.curryNight(korma, naan)
        joe.postJson<List<MealDto>>("/api/menus/${menu.id}/plan", obj("date" to "2027-01-02"))
        val renamed = joe.putJson<MenuDto>("/api/menus/${menu.id}", obj("name" to "Curry", "people" to 2, "dishes" to listOf(mapOf("recipeId" to naan, "servings" to 2), mapOf("recipeId" to korma, "servings" to 2))))
        assertEquals(listOf(naan, korma), renamed.dishes.map { it.recipeId })

        joe.deleteOk("/api/recipes/$naan")
        assertEquals(listOf(korma), joe.getJson<List<MenuDto>>("/api/menus").single().dishes.map { it.recipeId })
        joe.deleteOk("/api/menus/${menu.id}")
        assertEquals(listOf("Korma"), joe.getJson<List<RecipeSummary>>("/api/recipes").map { it.name })
        // The plan keeps the menu's dishes together under the name it was planned with.
        assertEquals(listOf("Curry night", "Curry night"), joe.week().map { it.menu?.name })
        assertEquals(listOf(null, null), joe.week().map { it.menu?.menuId })
    }

    @Test
    fun `menus are checked before they're saved`() = lekkerTest {
        val joe = signedIn()
        val korma = joe.recipe("Korma", 4)
        suspend fun status(name: String = "Curry", people: Int = 4, vararg dishes: Pair<Long, Int>) =
            joe.post("/api/menus") { jsonBody(obj("name" to name, "people" to people, "dishes" to dishes.map { mapOf("recipeId" to it.first, "servings" to it.second) })) }.status
        assertEquals(HttpStatusCode.BadRequest, status(name = " ", dishes = arrayOf(korma to 4)))
        assertEquals(HttpStatusCode.BadRequest, status(people = 0, dishes = arrayOf(korma to 4)))
        assertEquals(HttpStatusCode.BadRequest, status())
        assertEquals(HttpStatusCode.BadRequest, status(dishes = arrayOf(korma to 0)))
        assertEquals(HttpStatusCode.BadRequest, status(dishes = arrayOf(korma to 4, korma to 2)))
        assertEquals(HttpStatusCode.BadRequest, status(dishes = arrayOf(999L to 4)))
        assertEquals(HttpStatusCode.Created, status(dishes = arrayOf(korma to 4)))
    }
}
