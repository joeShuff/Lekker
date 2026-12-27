package app.lekker

import app.lekker.core.db
import app.lekker.core.now
import app.lekker.auth.MeResponse
import app.lekker.auth.NewApiToken
import app.lekker.ingredients.CategoryDto
import app.lekker.ingredients.IngredientDto
import app.lekker.plan.MealDto
import app.lekker.recipes.RecipeDetail
import app.lekker.shopping.AddedItems
import app.lekker.shopping.Checkoff
import app.lekker.shopping.Purchases
import app.lekker.shopping.ShopCheckoffs
import app.lekker.shopping.ShopDto
import app.lekker.shopping.ShopOrderLearner
import app.lekker.shopping.ShoppingItemDto
import app.lekker.shopping.ShoppingListDetail
import app.lekker.shopping.ShoppingListSummary
import app.lekker.shopping.ItemChange
import app.lekker.shopping.ItemEventDto
import app.lekker.shopping.ItemMemory
import app.lekker.shopping.ShoppingItemEvents
import app.lekker.shopping.ShoppingItems
import app.lekker.shopping.Suggestion
import app.lekker.shopping.SuggestionVariant
import app.lekker.shopping.UndoneEvent
import app.lekker.shopping.WantedFor
import app.lekker.shopping.decayedScore
import app.lekker.shopping.itemKey
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.runBlocking
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update
import java.time.Instant
import java.time.temporal.ChronoUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ShoppingTest {
    private suspend fun io.ktor.client.HttpClient.firstList() = getJson<List<ShoppingListSummary>>("/api/shopping-lists").first()

    @Test
    fun `new household has a list and quick add parses text`() = lekkerTest {
        val joe = signedIn()
        val list = joe.firstList()
        assertEquals("Shopping", list.name)
        val milk = joe.postJson<ShoppingItemDto>("/api/shopping-lists/${list.id}/items", mapOf("text" to "2 l semi-skimmed milk"))
        assertEquals("semi-skimmed milk", milk.name)
        assertEquals(2.0, milk.amount)
        assertEquals("l", milk.unit)
        assertEquals("Dairy & eggs", milk.categoryName)
        assertEquals("Joe", milk.addedBy)
        assertEquals(1, joe.firstList().uncheckedCount)
    }

    @Test
    fun `free text items with note, priority and tags`() = lekkerTest {
        val joe = signedIn()
        val list = joe.firstList()
        val item = joe.postJson<ShoppingItemDto>("/api/shopping-lists/${list.id}/items", obj(
            "name" to "Bin bags", "note" to "the big ones", "priority" to "urgent", "tags" to listOf("Home", "aldi"),
        ))
        assertNull(item.ingredientId)
        assertEquals("the big ones", item.note)
        assertEquals(listOf("aldi", "home"), item.tags)
        assertEquals(1, joe.firstList().urgentCount)
        assertEquals(listOf("aldi", "home"), joe.getJson<List<String>>("/api/shopping-tags"))

        val patched = joe.patchJson<ShoppingItemDto>("/api/shopping-items/${item.id}", obj("priority" to "optional", "tags" to listOf<String>()))
        assertEquals("optional", patched.priority)
        assertEquals(emptyList(), patched.tags)
    }

    @Test
    fun `items link to ingredients and take their aisle`() = lekkerTest {
        val joe = signedIn()
        val veg = joe.getJson<List<CategoryDto>>("/api/categories").first()
        val onion = joe.postJson<IngredientDto>("/api/ingredients", obj("name" to "Onion", "pluralName" to "Onions", "categoryId" to veg.id))
        val list = joe.firstList()
        val item = joe.postJson<ShoppingItemDto>("/api/shopping-lists/${list.id}/items", mapOf("text" to "3 onions"))
        assertEquals(onion.id, item.ingredientId)
        assertEquals("Fruit & veg", item.categoryName)
    }

    @Test
    fun `ingredient without an aisle uses the common item aisle`() = lekkerTest {
        val joe = signedIn()
        val eggs = joe.postJson<IngredientDto>("/api/ingredients", obj("name" to "eggs"))
        val item = joe.postJson<ShoppingItemDto>("/api/shopping-lists/${joe.firstList().id}/items", mapOf("text" to "6 eggs"))
        assertEquals(eggs.id, item.ingredientId)
        assertEquals("Dairy & eggs", item.categoryName)
    }

    @Test
    fun `adding the same thing merges amounts, and adds afresh once ticked`() = lekkerTest {
        val joe = signedIn()
        val list = joe.firstList()
        val a = joe.postJson<ShoppingItemDto>("/api/shopping-lists/${list.id}/items", mapOf("text" to "500g mince"))
        val b = joe.postJson<ShoppingItemDto>("/api/shopping-lists/${list.id}/items", mapOf("text" to "1 kg Mince"))
        assertEquals(a.id, b.id)
        assertEquals(1500.0, b.amount)
        assertEquals("g", b.unit)

        joe.postJson<ShoppingItemDto>("/api/shopping-items/${a.id}/check")
        val detail = joe.getJson<ShoppingListDetail>("/api/shopping-lists/${list.id}")
        assertEquals(0, detail.items.size)
        assertEquals(1, detail.recent.size)

        val again = joe.postJson<ShoppingItemDto>("/api/shopping-lists/${list.id}/items", mapOf("text" to "250g mince"))
        assertTrue(again.id != a.id)
        assertEquals(250.0, again.amount)
        assertNull(again.checkedAt)
        assertEquals(1, joe.getJson<ShoppingListDetail>("/api/shopping-lists/${list.id}").recent.size)
    }

    @Test
    fun `adding a ticked item again leaves its old note and tags behind`() = lekkerTest {
        val joe = signedIn()
        val list = joe.firstList()
        val first = joe.postJson<ShoppingItemDto>("/api/shopping-lists/${list.id}/items", obj(
            "name" to "Tomatoes", "note" to "on the vine", "tags" to listOf("christmas"),
        ))
        joe.postJson<ShoppingItemDto>("/api/shopping-items/${first.id}/check")

        val plain = joe.postJson<ShoppingItemDto>("/api/shopping-lists/${list.id}/items", obj("name" to "Tomatoes", "tags" to listOf<String>()))
        assertNull(plain.note)
        assertEquals(emptyList(), plain.tags)

        // Plain and with extras are different things on the list; the same extras add up.
        val tagged = joe.patchJson<ShoppingItemDto>("/api/shopping-items/${plain.id}", obj("tags" to listOf("big shop"), "note" to "Cherry"))
        val beside = joe.postJson<ShoppingItemDto>("/api/shopping-lists/${list.id}/items", obj("name" to "tomatoes", "tags" to listOf<String>()))
        assertTrue(beside.id != tagged.id)
        assertEquals(emptyList(), beside.tags)
        val merged = joe.postJson<ShoppingItemDto>("/api/shopping-lists/${list.id}/items", obj(
            "text" to "2 tomatoes", "note" to "cherry", "tags" to listOf("Big shop"),
        ))
        assertEquals(tagged.id, merged.id)
        assertEquals(2.0, merged.amount)
        assertEquals(2, joe.getJson<ShoppingListDetail>("/api/shopping-lists/${list.id}").items.size)

        // Unticking from "Recently bought" brings back that exact item.
        val back = joe.postJson<ShoppingItemDto>("/api/shopping-items/${first.id}/uncheck")
        assertEquals("on the vine", back.note)
        assertEquals(listOf("christmas"), back.tags)
    }

    @Test
    fun `suggestions offer the notes and tags an item was added with`() = lekkerTest {
        val joe = signedIn()
        val list = joe.firstList()
        fun add(vararg pairs: Pair<String, Any?>) = runBlocking {
            val item = joe.postJson<ShoppingItemDto>("/api/shopping-lists/${list.id}/items", obj("name" to "Tomatoes", *pairs))
            joe.postJson<ShoppingItemDto>("/api/shopping-items/${item.id}/check")
            item
        }
        add("note" to "on the vine", "tags" to listOf("Christmas"))
        add()
        add("tags" to listOf("big shop"))
        add("note" to "on the vine", "tags" to listOf("christmas"))
        add("note" to "cherry")
        val last = add("note" to "tinned")
        joe.patchJson<ShoppingItemDto>("/api/shopping-items/${last.id}", obj("note" to "tinned, chopped"))

        val tomatoes = joe.getJson<List<Suggestion>>("/api/shopping-suggestions").single { it.name == "Tomatoes" }
        assertEquals(
            listOf(SuggestionVariant("tinned, chopped"), SuggestionVariant("tinned"), SuggestionVariant("cherry")),
            tomatoes.variants,
        )
        assertEquals(6, tomatoes.uses)
    }

    @Test
    fun `items bought lately are suggested first`() = lekkerTest {
        val joe = signedIn()
        val list = joe.firstList()
        val householdId = joe.getJson<app.lekker.auth.MeResponse>("/api/me").currentHouseholdId!!
        // Bought 20 times, but last a year ago.
        runBlocking {
            db {
                ItemMemory.insert {
                    it[ItemMemory.householdId] = householdId
                    it[nameKey] = "quinoa"
                    it[name] = "Quinoa"
                    it[uses] = 20
                    it[score] = 20.0
                    it[lastUsed] = now().minusDays(365)
                }
            }
        }
        joe.postJson<ShoppingItemDto>("/api/shopping-lists/${list.id}/items", mapOf("name" to "Quark"))
            .also { joe.postJson<ShoppingItemDto>("/api/shopping-items/${it.id}/check") }
        val names = joe.getJson<List<Suggestion>>("/api/shopping-suggestions").map { it.name }
        assertTrue(names.indexOf("Quark") < names.indexOf("Quinoa"))
    }

    private fun purchases() = runBlocking { db { Purchases.selectAll().orderBy(Purchases.id).toList() } }

    private suspend fun io.ktor.client.HttpClient.suggestion(name: String) =
        getJson<List<Suggestion>>("/api/shopping-suggestions").single { it.name == name }

    @Test
    fun `ticking records what was bought, and it outlives the list`() = lekkerTest {
        val joe = signedIn()
        val shop = joe.postJson<List<ShopDto>>("/api/shops", mapOf("name" to "Lidl")).single()
        val list = joe.firstList()
        val quark = joe.postJson<ShoppingItemDto>("/api/shopping-lists/${list.id}/items", mapOf("text" to "500 g Quark"))
        joe.postJson<ShoppingItemDto>("/api/shopping-lists/${list.id}/items", mapOf("name" to "Kvass"))
        assertEquals(0, joe.suggestion("Quark").uses)

        // Ticking twice is still one purchase.
        repeat(2) { joe.postJson<ShoppingItemDto>("/api/shopping-items/${quark.id}/check", mapOf("shopId" to shop.id)) }
        joe.postJson<Unit>("/api/shopping-lists/${list.id}/clear-checked")

        val bought = purchases().single()
        assertEquals("Quark", bought[Purchases.name])
        assertEquals(500.0, bought[Purchases.amount])
        assertEquals("g", bought[Purchases.unit])
        assertEquals(shop.id, bought[Purchases.shopId])
        assertNull(bought[Purchases.itemId])
        assertEquals(1, joe.suggestion("Quark").uses)
        assertEquals(0, joe.suggestion("Kvass").uses)
    }

    @Test
    fun `unticking a mistake takes the purchase back, unticking days later doesn't`() = lekkerTest {
        val joe = signedIn()
        val item = joe.postJson<ShoppingItemDto>("/api/shopping-lists/${joe.firstList().id}/items", mapOf("name" to "Quark"))
        joe.postJson<ShoppingItemDto>("/api/shopping-items/${item.id}/check")
        joe.postJson<ShoppingItemDto>("/api/shopping-items/${item.id}/uncheck")
        assertEquals(0, purchases().size)
        assertEquals(0, joe.suggestion("Quark").uses)
        assertEquals(0.0, joe.suggestion("Quark").score, 1e-6)

        joe.postJson<ShoppingItemDto>("/api/shopping-items/${item.id}/check")
        runBlocking { db { Purchases.update({ Purchases.itemId eq item.id }) { it[boughtAt] = now().minusDays(3) } } }
        joe.postJson<ShoppingItemDto>("/api/shopping-items/${item.id}/uncheck")
        joe.postJson<ShoppingItemDto>("/api/shopping-items/${item.id}/check")
        assertEquals(2, purchases().size)
        assertEquals(2, joe.suggestion("Quark").uses)
    }

    @Test
    fun `purchases follow an ingredient that's merged into another`() = lekkerTest {
        val joe = signedIn()
        val from = joe.postJson<IngredientDto>("/api/ingredients", obj("name" to "Spud"))
        val into = joe.postJson<IngredientDto>("/api/ingredients", obj("name" to "Potato"))
        val item = joe.postJson<ShoppingItemDto>("/api/shopping-lists/${joe.firstList().id}/items", mapOf("name" to "Spud"))
        joe.postJson<ShoppingItemDto>("/api/shopping-items/${item.id}/check")
        joe.postJson<IngredientDto>("/api/ingredients/${from.id}/merge", mapOf("intoId" to into.id))
        assertEquals(into.id, purchases().single()[Purchases.ingredientId])
    }

    @Test
    fun `scores halve every 30 days`() {
        val t = now()
        assertEquals(4.0, decayedScore(4.0, t, t))
        assertEquals(2.0, decayedScore(4.0, t.minusDays(30), t), 1e-9)
        assertEquals(1.0, decayedScore(4.0, t.minusDays(60), t), 1e-9)
    }

    @Test
    fun `items ticked over 30 days ago are deleted`() = lekkerTest {
        val joe = signedIn()
        val list = joe.firstList()
        val old = joe.postJson<ShoppingItemDto>("/api/shopping-lists/${list.id}/items", mapOf("name" to "Old"))
        val recent = joe.postJson<ShoppingItemDto>("/api/shopping-lists/${list.id}/items", mapOf("name" to "Recent"))
        joe.postJson<ShoppingItemDto>("/api/shopping-items/${old.id}/check")
        joe.postJson<ShoppingItemDto>("/api/shopping-items/${recent.id}/check")
        runBlocking {
            db {
                ShoppingItems.update({ ShoppingItems.id eq old.id }) { it[checkedAt] = now().minusDays(31) }
                ShoppingItems.update({ ShoppingItems.id eq recent.id }) { it[checkedAt] = now().minusDays(13) }
            }
        }
        joe.getJson<ShoppingListDetail>("/api/shopping-lists/${list.id}")
        val left = runBlocking { db { ShoppingItems.selectAll().map { it[ShoppingItems.id].value } } }
        assertEquals(listOf(recent.id), left)
    }

    @Test
    fun `plurals merge with the singular already on the list`() = lekkerTest {
        val joe = signedIn()
        val list = joe.firstList()
        val a = joe.postJson<ShoppingItemDto>("/api/shopping-lists/${list.id}/items", mapOf("text" to "courgette"))
        val b = joe.postJson<ShoppingItemDto>("/api/shopping-lists/${list.id}/items", mapOf("text" to "2 courgettes"))
        assertEquals(a.id, b.id)
        assertEquals(2.0, b.amount)
        assertEquals("Fruit & veg", b.categoryName)
        assertEquals(1, joe.getJson<ShoppingListDetail>("/api/shopping-lists/${list.id}").items.size)
        // And the other way round, with an aisle remembered under the plural.
        val t = joe.postJson<ShoppingItemDto>("/api/shopping-lists/${list.id}/items", mapOf("text" to "1 tomato"))
        assertEquals("Fruit & veg", t.categoryName)
        assertEquals(1, joe.getJson<List<Suggestion>>("/api/shopping-suggestions").count { it.name.lowercase().startsWith("courgette") })
    }

    @Test
    fun `plurals find the singular ingredient`() = lekkerTest {
        val joe = signedIn()
        val egg = joe.postJson<IngredientDto>("/api/ingredients", obj("name" to "Egg"))
        val item = joe.postJson<ShoppingItemDto>("/api/shopping-lists/${joe.firstList().id}/items", mapOf("text" to "6 eggs"))
        assertEquals(egg.id, item.ingredientId)
    }

    @Test
    fun `name forms cover simple plurals`() {
        assertEquals(listOf("courgettes", "courgette"), app.lekker.ingredients.nameForms("Courgettes"))
        assertTrue("tomato" in app.lekker.ingredients.nameForms("tomatoes"))
        assertTrue("cherry tomatoes" in app.lekker.ingredients.nameForms("cherry tomato"))
        assertTrue("berry" in app.lekker.ingredients.nameForms("berries"))
        assertEquals(listOf("cress"), app.lekker.ingredients.nameForms("cress"))
    }

    @Test
    fun `amounts that can't be added up go in the note`() = lekkerTest {
        val joe = signedIn()
        val list = joe.firstList()
        joe.postJson<ShoppingItemDto>("/api/shopping-lists/${list.id}/items", mapOf("text" to "1 can chopped tomatoes"))
        val b = joe.postJson<ShoppingItemDto>("/api/shopping-lists/${list.id}/items", mapOf("text" to "400 g chopped tomatoes"))
        assertEquals(1.0, b.amount)
        assertEquals("can", b.unit)
        assertEquals("+ 400 g", b.note)
    }

    @Test
    fun `free text remembers its aisle`() = lekkerTest {
        val joe = signedIn()
        val household = joe.getJson<List<CategoryDto>>("/api/categories").first { it.name == "Household" }
        val list = joe.firstList()
        val foil = joe.postJson<ShoppingItemDto>("/api/shopping-lists/${list.id}/items", mapOf("name" to "Foil"))
        joe.patchJson<ShoppingItemDto>("/api/shopping-items/${foil.id}", obj("categoryId" to household.id))
        joe.deleteOk("/api/shopping-items/${foil.id}")
        val again = joe.postJson<ShoppingItemDto>("/api/shopping-lists/${list.id}/items", mapOf("name" to "foil"))
        assertEquals(household.id, again.categoryId)
    }

    @Test
    fun `bulk add and suggestions`() = lekkerTest {
        val joe = signedIn()
        val list = joe.firstList()
        val added = joe.postJson<AddedItems>("/api/shopping-lists/${list.id}/items/bulk", obj(
            "items" to listOf(mapOf("name" to "Eggs", "amount" to 6), mapOf("name" to "Bread"), mapOf("name" to "eggs", "amount" to 6)),
        ))
        assertEquals(2, added.items.size)
        assertEquals(12.0, added.items.first { it.name == "Eggs" }.amount)
        val s = joe.getJson<List<Suggestion>>("/api/shopping-suggestions")
        assertTrue(s.any { it.name == "Bread" })
    }

    @Test
    fun `bulk stored ingredients from recipes are checked before they are bought`() = lekkerTest {
        val joe = signedIn()
        val items = "/api/shopping-lists/${joe.firstList().id}/items"
        val rice = joe.postJson<IngredientDto>("/api/ingredients", obj("name" to "Rice", "bulkStored" to true))
        assertTrue(rice.bulkStored)
        // An edit that doesn't mention it leaves it alone.
        assertTrue(joe.putJson<IngredientDto>("/api/ingredients/${rice.id}", obj("name" to "Rice", "notes" to "basmati")).bulkStored)
        val curry = joe.postJson<RecipeDetail>("/api/recipes", obj(
            "name" to "Curry", "servings" to 2,
            "ingredients" to listOf(mapOf("name" to "Rice", "amount" to 200, "unit" to "g"), mapOf("name" to "Chicken", "amount" to 300, "unit" to "g")),
        ))
        suspend fun shopForCurry() = joe.postJson<AddedItems>("$items/bulk", obj(
            "items" to curry.ingredients.map { mapOf("ingredientId" to it.ingredientId, "amount" to it.amount, "unit" to it.unit, "recipeId" to curry.id) },
        )).items

        val (chicken, toCheck) = shopForCurry().partition { !it.checkIfNeeded }
        assertEquals(listOf("Chicken"), chicken.map { it.name })
        assertEquals(listOf("Rice"), toCheck.map { it.name })

        // Another recipe adds to it, and it still needs checking.
        val more = shopForCurry().single { it.name == "Rice" }
        assertEquals(400.0, more.amount)
        assertTrue(more.checkIfNeeded)

        // Once it's needed, it stays needed when another recipe wants it.
        assertFalse(joe.patchJson<ShoppingItemDto>("/api/shopping-items/${more.id}", obj("checkIfNeeded" to false)).checkIfNeeded)
        assertFalse(shopForCurry().single { it.name == "Rice" }.checkIfNeeded)
    }

    @Test
    fun `bulk stored ingredients added by hand are simply to buy`() = lekkerTest {
        val joe = signedIn()
        val items = "/api/shopping-lists/${joe.firstList().id}/items"
        val rice = joe.postJson<IngredientDto>("/api/ingredients", obj("name" to "Rice", "bulkStored" to true))
        val risotto = joe.postJson<RecipeDetail>("/api/recipes", obj("name" to "Risotto", "servings" to 2, "ingredients" to listOf(mapOf("name" to "Rice"))))
        assertTrue(joe.postJson<ShoppingItemDto>(items, obj("ingredientId" to rice.id, "recipeId" to risotto.id)).checkIfNeeded)
        // Writing it down says it's needed, even while it was waiting to be checked.
        assertFalse(joe.postJson<ShoppingItemDto>(items, mapOf("text" to "1 kg rice")).checkIfNeeded)
        assertEquals(1, joe.firstList().uncheckedCount)
    }

    @Test
    fun `merging keeps an ingredient bulk stored`() = lekkerTest {
        val joe = signedIn()
        val from = joe.postJson<IngredientDto>("/api/ingredients", obj("name" to "Basmati", "bulkStored" to true))
        val into = joe.postJson<IngredientDto>("/api/ingredients", obj("name" to "Rice"))
        assertTrue(joe.postJson<IngredientDto>("/api/ingredients/${from.id}/merge", obj("intoId" to into.id)).bulkStored)
    }

    @Test
    fun `learns the order you shop in`() = lekkerTest {
        val joe = signedIn()
        val shop = joe.postJson<List<ShopDto>>("/api/shops", mapOf("name" to "Tesco")).single()
        val list = joe.firstList()
        joe.patchJson<ShoppingListDetail>("/api/shopping-lists/${list.id}", obj("name" to "Shopping", "shopId" to shop.id))
        val names = listOf("Bananas", "Bread", "Milk", "Beer")
        val items = names.map { joe.postJson<ShoppingItemDto>("/api/shopping-lists/${list.id}/items", mapOf("name" to it)) }

        // Two earlier trips: beer first, then milk, bread, bananas.
        val householdId = joe.getJson<app.lekker.auth.MeResponse>("/api/me").currentHouseholdId!!
        runBlocking {
            db {
                listOf(3L, 2L).forEach { daysAgo ->
                    listOf("Beer", "Milk", "Bread", "Bananas").forEachIndexed { i, n ->
                        ShopCheckoffs.insert {
                            it[ShopCheckoffs.householdId] = householdId
                            it[shopId] = shop.id
                            it[itemKey] = itemKey(null, n)
                            it[checkedAt] = now().minusDays(daysAgo).plusMinutes(i.toLong())
                        }
                    }
                }
            }
        }
        val detail = joe.getJson<ShoppingListDetail>("/api/shopping-lists/${list.id}")
        assertTrue(detail.learnedOrder)
        assertEquals(listOf("Beer", "Milk", "Bread", "Bananas"), detail.items.map { it.name })

        // Ticking in the shop records the trip.
        joe.postJson<ShoppingItemDto>("/api/shopping-items/${items[0].id}/check")
        assertEquals(2, joe.getJson<List<ShopDto>>("/api/shops").single().trips)

        // Without a shop the list falls back to aisles.
        joe.postJson<Unit>("/api/shops/${shop.id}/forget-order")
        assertFalse(joe.getJson<ShoppingListDetail>("/api/shopping-lists/${list.id}").learnedOrder)
    }

    @Test
    fun `the order stays put during a trip, and is learned from once it's over`() = lekkerTest {
        val joe = signedIn()
        val shop = joe.postJson<List<ShopDto>>("/api/shops", mapOf("name" to "Lidl")).single()
        val list = joe.firstList()
        val names = listOf("Bananas", "Bread", "Milk", "Beer", "Crisps")
        val items = names.associateWith { joe.postJson<ShoppingItemDto>("/api/shopping-lists/${list.id}/items", mapOf("name" to it)) }
        suspend fun detail() = joe.getJson<ShoppingListDetail>("/api/shopping-lists/${list.id}?shopId=${shop.id}")
        suspend fun tick(name: String) = joe.postJson<ShoppingItemDto>("/api/shopping-items/${items.getValue(name).id}/check", mapOf("shopId" to shop.id))
        suspend fun trips() = joe.getJson<List<ShopDto>>("/api/shops").single().trips
        fun daysPass() = runBlocking {
            db {
                val ticks = ShopCheckoffs.selectAll().map { it[ShopCheckoffs.id] to it[ShopCheckoffs.checkedAt] }
                for ((id, at) in ticks) ShopCheckoffs.update({ ShopCheckoffs.id eq id }) { it[checkedAt] = at.minusDays(3) }
            }
        }
        val firstTrip = listOf("Crisps", "Beer", "Milk", "Bread", "Bananas")
        firstTrip.forEach { tick(it) }
        daysPass()
        // Everything is wanted again.
        runBlocking { db { ShoppingItems.update { it[checkedAt] = null } } }
        assertEquals(1, trips())

        // The third tick would be enough for a second trip, which is when the order used to change.
        val before = detail()
        assertFalse(before.learnedOrder)
        val left = before.items.map { it.name }.toMutableList()
        for (name in listOf("Bananas", "Milk", "Bread")) {
            tick(name)
            left -= name
            val now = detail()
            assertFalse(now.learnedOrder)
            assertEquals(left, now.items.map { it.name })
        }
        assertEquals(1, trips())

        daysPass()
        assertEquals(2, trips())
        assertTrue(detail().learnedOrder)
    }

    @Test
    fun `a tick undone on the same trip isn't learned`() = lekkerTest {
        val joe = signedIn()
        val shop = joe.postJson<List<ShopDto>>("/api/shops", mapOf("name" to "Lidl")).single()
        val list = joe.firstList()
        val (slip, bought) = listOf("Milk", "Bread").map { joe.postJson<ShoppingItemDto>("/api/shopping-lists/${list.id}/items", mapOf("name" to it)) }
        for (i in listOf(slip, bought)) joe.postJson<ShoppingItemDto>("/api/shopping-items/${i.id}/check", mapOf("shopId" to shop.id))
        fun learned() = runBlocking { db { ShopCheckoffs.selectAll().map { it[ShopCheckoffs.itemKey] }.toSet() } }
        assertEquals(setOf(itemKey(slip.ingredientId, "Milk"), itemKey(bought.ingredientId, "Bread")), learned())

        assertNull(joe.postJson<ShoppingItemDto>("/api/shopping-items/${slip.id}/uncheck").checkedAt)
        assertEquals(setOf(itemKey(bought.ingredientId, "Bread")), learned())

        // Bought last week and wanted again: that trip still counts.
        val lastWeek = now().minusDays(7).truncatedTo(ChronoUnit.SECONDS)
        runBlocking {
            db {
                ShoppingItems.update({ ShoppingItems.id eq bought.id }) { it[checkedAt] = lastWeek }
                ShopCheckoffs.update { it[checkedAt] = lastWeek }
            }
        }
        joe.postJson<ShoppingItemDto>("/api/shopping-items/${bought.id}/uncheck")
        assertEquals(setOf(itemKey(bought.ingredientId, "Bread")), learned())
    }

    @Test
    fun `an item remembers who added it, why, and what happened since`() = lekkerTest {
        val joe = signedIn()
        val shop = joe.postJson<List<ShopDto>>("/api/shops", mapOf("name" to "Lidl")).single()
        val list = joe.firstList()
        val mince = joe.postJson<IngredientDto>("/api/ingredients", obj("name" to "Beef mince"))
        val chilli = joe.postJson<RecipeDetail>("/api/recipes", obj(
            "name" to "Chilli", "servings" to 4, "ingredients" to listOf(mapOf("ingredientId" to mince.id, "amount" to 500, "unit" to "g")),
        ))
        val meal = joe.postJson<MealDto>("/api/meal-plan", obj("date" to "2026-12-26", "slot" to "dinner", "recipeId" to chilli.id))
        suspend fun history(id: Long) = joe.getJson<List<ItemEventDto>>("/api/shopping-items/$id/history")

        val item = joe.postJson<ShoppingItemDto>("/api/shopping-lists/${list.id}/items", obj(
            "ingredientId" to mince.id, "amount" to 500, "unit" to "g", "recipeId" to chilli.id, "mealIds" to listOf(meal.id),
        ))
        // The same thing again, by an assistant and for the recipe itself.
        val key = joe.postJson<NewApiToken>("/api/tokens", mapOf("name" to "Home Assistant")).token
        newClient().post("/api/shopping-lists/${list.id}/items") {
            header("Authorization", "Bearer $key")
            jsonBody(obj("ingredientId" to mince.id, "amount" to 1, "unit" to "kg", "recipeId" to chilli.id))
        }.ensureOk()
        joe.patchJson<ShoppingItemDto>("/api/shopping-items/${item.id}", obj("name" to "Beef mince", "amount" to 2, "unit" to "kg", "note" to "lean"))
        // Saving without changing anything isn't worth a line.
        joe.patchJson<ShoppingItemDto>("/api/shopping-items/${item.id}", obj("name" to "Beef mince", "amount" to 2, "unit" to "kg", "note" to "lean"))
        joe.postJson<ShoppingItemDto>("/api/shopping-items/${item.id}/check", mapOf("shopId" to shop.id))
        joe.postJson<ShoppingItemDto>("/api/shopping-items/${item.id}/check", mapOf("shopId" to shop.id))
        joe.postJson<ShoppingItemDto>("/api/shopping-items/${item.id}/uncheck")

        val events = history(item.id).reversed()
        assertEquals(listOf("added", "added_more", "changed", "ticked", "unticked"), events.map { it.kind })
        assertTrue(events.all { it.by == "Joe" })
        val (added, more, changed, ticked) = events.map { it.details }
        assertEquals(500.0 to "g", added.amount to added.unit)
        assertEquals(listOf(WantedFor("Chilli", "2026-12-26")), added.wantedFor)
        assertNull(added.via)
        assertEquals(1.0 to "kg", more.amount to more.unit)
        assertEquals(listOf(WantedFor("Chilli")), more.wantedFor)
        assertEquals("Home Assistant", more.via)
        assertEquals(listOf(ItemChange("amount", "1500.0", "2.0", "g", "kg"), ItemChange("note", null, "lean")), changed.changes)
        assertEquals("Lidl", ticked.shopName)

        // Removed, it's gone from the app but its history is kept.
        joe.deleteOk("/api/shopping-items/${item.id}")
        assertEquals(HttpStatusCode.NotFound, joe.get("/api/shopping-items/${item.id}/history").status)
        val kept = db { ShoppingItemEvents.selectAll().where { ShoppingItemEvents.itemId eq item.id }.map { it[ShoppingItemEvents.kind] to it[ShoppingItemEvents.name] } }
        assertEquals(listOf("added", "added_more", "changed", "ticked", "unticked", "removed").map { it to "Beef mince" }, kept)

        // Another household can't read it, or have its meals named.
        val eggs = joe.postJson<ShoppingItemDto>("/api/shopping-lists/${list.id}/items", obj("name" to "Eggs"))
        joe.postJson<MeResponse>("/api/households", mapOf("name" to "Elsewhere"))
        assertEquals(HttpStatusCode.NotFound, joe.get("/api/shopping-items/${eggs.id}/history").status)
        val milk = joe.postJson<ShoppingItemDto>("/api/shopping-lists/${joe.firstList().id}/items", obj("name" to "Milk", "mealIds" to listOf(meal.id)))
        assertEquals(emptyList(), history(milk.id).single().details.wantedFor)
    }

    @Test
    fun `a household can see what happened on its lists lately`() = lekkerTest {
        val joe = signedIn()
        suspend fun history() = joe.getJson<List<ItemEventDto>>("/api/shopping-history")
        val list = joe.firstList()
        val milk = joe.postJson<ShoppingItemDto>("/api/shopping-lists/${list.id}/items", obj("name" to "Milk"))
        val party = joe.postJson<ShoppingListDetail>("/api/shopping-lists", mapOf("name" to "Party"))
        joe.postJson<ShoppingItemDto>("/api/shopping-lists/${party.id}/items", obj("name" to "Crisps"))
        joe.postJson<ShoppingItemDto>("/api/shopping-items/${milk.id}/check")
        joe.deleteOk("/api/shopping-items/${milk.id}")

        // Removed items are still in it.
        assertEquals(
            listOf("removed" to "Milk", "ticked" to "Milk", "added" to "Crisps", "added" to "Milk"),
            history().map { it.kind to it.name },
        )
        assertEquals(listOf(list.name, list.name, "Party", list.name), history().map { it.details.listName })
        assertTrue(history().all { it.by == "Joe" })

        // Old events stay in the database only.
        db { ShoppingItemEvents.update({ ShoppingItemEvents.kind eq "added" }) { it[at] = now().minusDays(15) } }
        assertEquals(listOf("removed", "ticked"), history().map { it.kind })

        // Another household has its own.
        joe.postJson<MeResponse>("/api/households", mapOf("name" to "Elsewhere"))
        assertEquals(emptyList(), history())
    }

    @Test
    fun `anything in the history can be undone until something else gets in the way`() = lekkerTest {
        val joe = signedIn()
        val list = joe.firstList()
        suspend fun history() = joe.getJson<List<ItemEventDto>>("/api/shopping-history")
        suspend fun item(name: String) = joe.getJson<ShoppingListDetail>("/api/shopping-lists/${list.id}").let { it.items + it.recent }.singleOrNull { it.name == name }
        suspend fun undoLatest() {
            val before = history()
            joe.post("/api/shopping-history/${before.first().id}/undo").ensureOk()
            // Nothing leaves the history: there's one more line, saying what it undid.
            val after = history()
            assertEquals(before.map { it.id }, after.drop(1).map { it.id })
            assertEquals(before.first().run { UndoneEvent(id, kind, at) }, after.first().details.undoes)
        }
        suspend fun add(vararg fields: Pair<String, Any?>) = joe.postJson<ShoppingItemDto>("/api/shopping-lists/${list.id}/items", obj(*fields))

        // Taken off "Check if needed" by accident.
        val tomatoes = joe.postJson<IngredientDto>("/api/ingredients", obj("name" to "Chopped tomatoes", "bulkStored" to true))
        val sauce = joe.postJson<RecipeDetail>("/api/recipes", obj(
            "name" to "Sauce", "servings" to 4, "ingredients" to listOf(mapOf("ingredientId" to tomatoes.id, "amount" to 2, "unit" to "can")),
        ))
        val tin = add("ingredientId" to tomatoes.id, "amount" to 2, "unit" to "can", "recipeId" to sauce.id)
        assertTrue(tin.checkIfNeeded)
        joe.patchJson<ShoppingItemDto>("/api/shopping-items/${tin.id}", obj("checkIfNeeded" to false))
        undoLatest()
        assertTrue(item("Chopped tomatoes")!!.checkIfNeeded)

        // Edited, including from no unit, no tags and no aisle. Undoing the undo does it again.
        val milk = add("name" to "Milk", "amount" to 2, "note" to "blue")
        val before = item("Milk")!!
        val aisle = joe.getJson<List<CategoryDto>>("/api/categories").first { it.id != before.categoryId }
        joe.patchJson<ShoppingItemDto>("/api/shopping-items/${milk.id}", obj(
            "name" to "Oat milk", "amount" to 1, "unit" to "l", "note" to "", "priority" to "urgent", "tags" to listOf("aldi", "party"), "categoryId" to aisle.id,
        ))
        val edited = item("Oat milk")
        undoLatest()
        assertEquals(before, item("Milk"))
        undoLatest()
        assertEquals(edited, item("Oat milk"))
        undoLatest()

        // Added again.
        add("name" to "Milk", "amount" to 3, "note" to "blue")
        assertEquals(5.0, item("Milk")!!.amount)
        val again = history().first()
        assertEquals("added_more", again.kind)
        undoLatest()
        assertEquals(2.0, item("Milk")!!.amount)
        assertFalse(history().single { it.id == again.id }.canUndo)
        assertEquals(HttpStatusCode.Conflict, joe.post("/api/shopping-history/${again.id}/undo").status)

        // Ticked off, put back, and ticked off again.
        joe.postJson<ShoppingItemDto>("/api/shopping-items/${milk.id}/check")
        undoLatest()
        assertNull(item("Milk")!!.checkedAt)
        undoLatest()
        assertNotNull(item("Milk")!!.checkedAt)
        undoLatest()

        // Removed: it comes back as it was, and only once.
        joe.patchJson<ShoppingItemDto>("/api/shopping-items/${milk.id}", obj("tags" to listOf("aldi")))
        val whole = item("Milk")
        joe.deleteOk("/api/shopping-items/${milk.id}")
        val removed = history().first()
        undoLatest()
        assertEquals(whole, item("Milk"))
        assertEquals(HttpStatusCode.Conflict, joe.post("/api/shopping-history/${removed.id}/undo").status)
        // Undoing that takes it off again.
        undoLatest()
        assertNull(item("Milk"))

        // Another household can't undo it.
        val event = history().first().id
        joe.postJson<MeResponse>("/api/households", mapOf("name" to "Elsewhere"))
        assertEquals(HttpStatusCode.NotFound, joe.post("/api/shopping-history/$event/undo").status)
    }

    @Test
    fun `undoing an aisle files the ingredient back too`() = lekkerTest {
        val joe = signedIn()
        val list = joe.firstList()
        val seeds = joe.postJson<IngredientDto>("/api/ingredients", obj("name" to "Zorblat seeds"))
        val aisle = joe.getJson<List<CategoryDto>>("/api/categories").first()
        val item = joe.postJson<ShoppingItemDto>("/api/shopping-lists/${list.id}/items", obj("ingredientId" to seeds.id))
        joe.patchJson<ShoppingItemDto>("/api/shopping-items/${item.id}", obj("categoryId" to aisle.id))
        val event = joe.getJson<List<ItemEventDto>>("/api/shopping-history").first()
        joe.post("/api/shopping-history/${event.id}/undo").ensureOk()
        assertNull(joe.getJson<ShoppingListDetail>("/api/shopping-lists/${list.id}").items.single().categoryId)
        assertNull(joe.getJson<List<IngredientDto>>("/api/ingredients").single { it.id == seeds.id }.categoryId)
    }

    @Test
    fun `learner leaves out the trip under way`() {
        val t0 = Instant.parse("2026-01-01T10:00:00Z")
        val trip = listOf("a", "b", "c").mapIndexed { i, k -> Checkoff(k, null, t0.plusSeconds(i * 60L)) }
        val last = trip.last().at
        assertEquals(0, ShopOrderLearner.learn(trip, last.plus(ShopOrderLearner.TRIP_GAP)).trips)
        assertEquals(1, ShopOrderLearner.learn(trip, last.plus(ShopOrderLearner.TRIP_GAP).plusSeconds(1)).trips)
    }

    @Test
    fun `learner weights recent trips and ignores tiny ones`() {
        val t0 = Instant.parse("2026-01-01T10:00:00Z")
        fun trip(day: Long, vararg keys: String) = keys.mapIndexed { i, k -> Checkoff(k, null, t0.plusSeconds(day * 86400 + i * 60L)) }
        val order = ShopOrderLearner.learn(
            trip(0, "a", "b", "c") + trip(1, "c", "b", "a") + trip(2, "c", "b", "a") + trip(3, "x"),
            at = t0.plusSeconds(4 * 86400),
        )
        assertEquals(3, order.trips)
        assertTrue(order.itemScores.getValue("c") < order.itemScores.getValue("a"))
        assertEquals(0.5, order.itemScores.getValue("b"), 1e-9)
        assertNull(order.itemScores["x"])
    }
}
