package app.lekker.client.recipes.domain

import app.lekker.ingredients.IngredientDto
import app.lekker.recipes.RecipeSummary
import app.lekker.recipes.RecipeUses
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class HavesTest {
    private fun library(vararg names: String) = names.mapIndexed { i, name -> IngredientDto(i + 1L, name, bulkStored = name == "Plain flour", usageCount = 1) }

    private val ingredients = library("Leek", "Chicken thighs", "Chicken breast", "Cream", "Plain flour", "Bacon", "Coconut milk")
    private val recipes = listOf("Pie", "Soup", "Curry", "Toast").mapIndexed { i, name -> RecipeSummary(i + 1L, name, servings = 4, updatedAt = "") }
    private val uses = listOf(
        RecipeUses(1, needed = listOf(1, 2, 4, 5), optional = listOf(6)),
        RecipeUses(2, needed = listOf(1), optional = listOf(4)),
        RecipeUses(3, needed = listOf(3, 7)),
    )
    private val leek = Have.One(1)
    private val chicken = Have.Any("chicken")

    private fun find(vararg haves: Have) = matchRecipes(haves.toList(), recipes, uses, ingredients)

    private fun names(matches: List<Match>) = matches.map { it.recipe.name }

    @Test
    fun matchesWholeWordsSingularOrPlural() {
        assertTrue(hasWords("Chicken thighs", "chicken"))
        assertTrue(hasWords("Chicken thighs", "thigh chicken"))
        assertFalse(hasWords("Chicken thighs", "chick"))
        assertTrue(hasWords("Leek", "leeks"))
        assertFalse(hasWords("Black peppercorns", "corn"))
        assertFalse(hasWords("Leek", " "))
    }

    @Test
    fun putsRecipesThatUseTheMostFirstThenThoseNeedingTheLeast() =
        assertEquals(listOf("Pie" to 2, "Soup" to 1, "Curry" to 1), find(leek, chicken).map { it.recipe.name to it.uses })

    @Test
    fun saysWhatElseIsNeededWithoutOptionalOrBulkStoredIngredients() {
        val pie = find(leek, chicken).first()
        assertEquals(listOf("Leek", "Chicken thighs"), pie.used)
        assertEquals(listOf("Cream"), pie.missing)
        assertEquals(emptyList(), find(leek).first { it.recipe.name == "Soup" }.missing)
    }

    @Test
    fun tellsOneKindFromEveryKind() {
        assertEquals(listOf("Curry"), names(find(Have.One(3))))
        assertEquals(listOf("Curry", "Pie"), names(find(chicken)))
    }

    @Test
    fun chickenIsNotChickenStockUnlessStockWasTyped() {
        val stock = library("Chicken stock", "Chicken stock cubes", "Chicken legs")
        assertEquals(listOf("Chicken legs"), chicken.covers(stock).map { it.name })
        assertEquals(listOf("Chicken stock"), Have.Any("stock").covers(stock).map { it.name })
    }

    @Test
    fun countsAnOptionalIngredientAsUsed() = assertEquals(listOf("Bacon"), find(Have.One(6)).single().used)

    @Test
    fun findsNothingWithoutHaves() = assertEquals(emptyList(), find())

    @Test
    fun offersEveryKindAheadOfEachOne() {
        val usable = ingredients.usedIn(uses)
        val options = haveOptions("Chicken ", usable, emptyList())
        assertEquals(listOf("Any chicken", "Chicken breast", "Chicken thighs"), options.map { it.label })
        assertEquals("Chicken thighs, Chicken breast", options.first().detail)
        assertEquals(listOf("Chicken breast"), haveOptions("chicken", usable, listOf(chicken, Have.One(2))).map { it.label })
        assertEquals(listOf("Leek"), haveOptions("lee", usable, emptyList()).map { it.label })
        // Exactly what was typed is likelier than every kind of it.
        assertEquals(listOf("Cheese", "Any cheese", "Goats cheese"), haveOptions("cheese", library("Goats cheese", "Cheese"), emptyList()).map { it.label })
    }

    @Test
    fun shortensLongLists() {
        assertEquals("a, b, c", shortList(listOf("a", "b", "c"), max = 2))
        assertEquals("a, b and 2 more", shortList(listOf("a", "b", "c", "d"), max = 2))
    }

    @Test
    fun findsRecipesByIngredient() {
        val both = mapOf(1L to listOf("Chicken thighs"), 3L to listOf("Chicken breast"))
        assertEquals(both, recipesWithIngredient(" CHICK", uses, ingredients))
        assertEquals(emptyMap(), recipesWithIngredient(" ", uses, ingredients))
    }
}
