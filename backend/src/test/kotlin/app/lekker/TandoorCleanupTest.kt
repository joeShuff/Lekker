package app.lekker

import app.lekker.imports.CleanIngredient
import app.lekker.imports.TandoorCleanup
import app.lekker.imports.TandoorImport
import kotlin.test.Test
import kotlin.test.assertEquals

/** Lines taken from a real Tandoor export, as Tandoor's parser stored them. */
class TandoorCleanupTest {
    private fun clean(amount: Double?, unit: String?, food: String, note: String? = null) =
        TandoorCleanup.clean(amount, unit, food, note)

    @Test
    fun `clean lines pass through`() {
        assertEquals(CleanIngredient("Soy sauce", 1.0, "tbsp", null), clean(1.0, "tbsp", "Soy sauce", ""))
        assertEquals(CleanIngredient("ginger", 1.0, "tsp", "grated"), clean(1.0, "teaspoon", "ginger", "grated"))
    }

    @Test
    fun `metric amount in brackets wins over cups`() {
        assertEquals(CleanIngredient("granulated sugar", 50.0, "g", null), clean(0.25, "Cup", "(50g) granulated sugar"))
        assertEquals(CleanIngredient("all-purpose flour", 300.0, "g", null), clean(2.0, "cups", "(300 g) all-purpose flour"))
        assertEquals(CleanIngredient("dry red wine", 250.0, "ml", "sub with beef broth"), clean(1.0, "cup", "(250ml) dry red wine", "(sub with beef broth)"))
    }

    @Test
    fun `spoons stay spoons and metric units keep their amount`() {
        assertEquals(CleanIngredient("lemon juice", 6.0, "tbsp", "90ml, about 2 lemons"), clean(6.0, "Tablespoons", "(90ml) lemon juice", "about 2 lemons"))
        assertEquals(CleanIngredient("coconut cream", 120.0, "ml", "*see note"), clean(120.0, "ml", "(½ cup) coconut cream", "*see note"))
    }

    @Test
    fun `split bracket across food and note`() {
        val c = clean(1.0, "Cup", "(16 Tbsp", "226g) unsalted butter, softened to room temperature")
        assertEquals("unsalted butter, softened to room temperature", c.name)
        assertEquals(226.0, c.amount)
        assertEquals("g", c.unit)
    }

    @Test
    fun `word taken for a unit joins the name`() {
        assertEquals(CleanIngredient("red onion halved and sliced", 1.0, null, null), clean(1.0, "red", "onion halved and sliced"))
        assertEquals(CleanIngredient("spring onions", 2.0, null, "roughly chopped"), clean(2.0, "spring", "onions", "roughly chopped"))
        assertEquals(CleanIngredient("garlic", 2.0, "clove", "minced"), clean(2.0, "garlic", "cloves", ", minced"))
        assertEquals(CleanIngredient("celery", 1.0, "stick", "finely chopped"), clean(1.0, "celery", "stick", "finely chopped"))
        assertEquals(CleanIngredient("bay leaf", 1.0, null, null), clean(1.0, "bay", "leaf", ""))
    }

    @Test
    fun `real units Lekker doesn't know stay in the note`() {
        assertEquals(CleanIngredient("Chopped tomatoes", 1.0, null, "Dose"), TandoorCleanup.clean(1.0, "Dose", "Chopped tomatoes", "", unitHasPlural = true))
    }

    @Test
    fun `size words become notes`() {
        assertEquals(CleanIngredient("egg", 1.0, null, "large, lightly beaten"), clean(1.0, "large", "egg", "lightly beaten"))
    }

    @Test
    fun `count word with bracketed details`() {
        val c = clean(2.0, "onions", "(large", "1.5 lb, 670 g) 1.5 670")
        assertEquals("onions", c.name)
        assertEquals(2.0, c.amount)
        assertEquals(null, c.unit)
        assertEquals("large, 670 g", c.note)
    }

    @Test
    fun `metric before a slash`() {
        assertEquals(CleanIngredient("plum tomatoes", 400.0, "g", "canned"), clean(400.0, "g/14oz", "plum tomatoes", "canned"))
        assertEquals("cup", TandoorCleanup.unit("US cup"))
        assertEquals("ml", TandoorCleanup.unit("milliliter(s)"))
        assertEquals("pc", TandoorCleanup.unit("Unit"))
    }

    @Test
    fun `size at the front of the name becomes a note`() {
        assertEquals(CleanIngredient("chopped tomatoes", 2.0, null, "400g can"), clean(2.0, null, "400g can chopped tomatoes"))
        assertEquals(CleanIngredient("chuck beef", 1.0, null, "2.5 lb"), clean(1.0, null, "2.5 lb chuck beef"))
    }

    @Test
    fun `stray brackets go to the note`() {
        val c = clean(0.3333, "cup", "(50g) flour ((plain / all purpose)", "GF - Note 2b)")
        assertEquals("flour", c.name)
        assertEquals(50.0, c.amount)
        assertEquals("plain / all purpose, GF - Note 2b", c.note)
    }

    @Test
    fun `tandoor categories match default aisles`() {
        val aisles = mapOf("fruit & veg" to 1L, "herbs & spices" to 2L, "chilled" to 3L, "cupboard" to 4L)
        assertEquals(1L, TandoorImport.matchAisle("Produce", aisles))
        assertEquals(1L, TandoorImport.matchAisle("Fresh Produce", aisles))
        assertEquals(2L, TandoorImport.matchAisle("Herbs and Spices", aisles))
        assertEquals(3L, TandoorImport.matchAisle("Refrigerated", aisles))
        assertEquals(4L, TandoorImport.matchAisle("Oil and Vinegar", aisles))
        assertEquals(null, TandoorImport.matchAisle("Asian", aisles))
    }
}
