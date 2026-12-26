package app.lekker.client.recipes.domain

import app.lekker.client.shopping.domain.bestMatches
import app.lekker.ingredients.IngredientDto
import app.lekker.ingredients.nameForms
import app.lekker.recipes.RecipeSummary
import app.lekker.recipes.RecipeUses

/** Something at home, to find recipes for. */
sealed interface Have {
    /** One ingredient from the library. */
    data class One(val ingredientId: Long) : Have

    /** Every kind of something: "chicken" is thighs, breasts and so on. */
    data class Any(val word: String) : Have

    /** How it's kept and passed on: "12" or "chicken". */
    fun toText() = when (this) {
        is One -> ingredientId.toString()
        is Any -> word
    }
}

fun haveOf(text: String): Have = text.toLongOrNull()?.let { Have.One(it) } ?: Have.Any(text)

private val gaps = Regex("[\\s,()/-]+")

private fun words(text: String) = text.lowercase().split(gaps).filter { it.isNotEmpty() }

/** Whether [name] has every word of [text], whole: "chicken" fits "chicken thighs", "corn" doesn't fit "peppercorns". */
fun hasWords(name: String, text: String): Boolean {
    val all = words(name)
    val wanted = words(text)
    return wanted.isNotEmpty() && wanted.all { word -> nameForms(word).any { it in all } }
}

/** Things made from an ingredient that having it doesn't give you: chicken isn't chicken stock. */
private val products = listOf("stock", "cube", "granules", "gravy", "powder", "sauce", "paste", "oil", "vinegar", "seasoning")

private fun isKindOf(name: String, text: String) = hasWords(name, text) && products.none { hasWords(name, it) && !hasWords(text, it) }

/** The ingredients this stands for. */
fun Have.covers(ingredients: List<IngredientDto>): List<IngredientDto> = when (this) {
    is Have.One -> ingredients.filter { it.id == ingredientId }
    is Have.Any -> ingredients.filter { isKindOf(it.name, word) }
}

/** A recipe that uses something at home. */
data class Match(
    val recipe: RecipeSummary,
    /** How many of the haves it uses. */
    val uses: Int,
    /** Its ingredients that are at home. */
    val used: List<String>,
    /** What else it needs, without optional ingredients and those stored in bulk. */
    val missing: List<String>,
)

private val RecipeUses.all get() = needed + optional

/** The recipes that use any of the [haves]: most haves used first, then fewest other things needed. */
fun matchRecipes(haves: List<Have>, recipes: List<RecipeSummary>, uses: List<RecipeUses>, ingredients: List<IngredientDto>): List<Match> {
    val byId = ingredients.associateBy { it.id }
    val covers = haves.map { have -> have.covers(ingredients).map { it.id }.toSet() }
    val atHome = covers.flatten().toSet()
    val usesOf = uses.associateBy { it.recipeId }
    fun names(ids: List<Long>) = ids.mapNotNull { byId[it]?.name }
    return recipes.mapNotNull { recipe ->
        val its = usesOf[recipe.id] ?: return@mapNotNull null
        val count = covers.count { cover -> its.all.any { it in cover } }
        if (count == 0) return@mapNotNull null
        Match(
            recipe,
            count,
            used = names(its.all.filter { it in atHome }),
            missing = names(its.needed.filter { it !in atHome && byId[it]?.bulkStored != true }),
        )
    }.sortedWith(compareBy({ -it.uses }, { it.missing.size }, { it.recipe.name.lowercase() }))
}

/** The ingredients that recipes use: nothing else can find one. */
fun List<IngredientDto>.usedIn(uses: List<RecipeUses>): List<IngredientDto> {
    val ids = uses.flatMap { it.all }.toSet()
    return filter { it.id in ids }
}

/** Something to add to the haves. [detail] says what it covers, if it's more than one ingredient. */
data class HaveOption(val have: Have, val label: String, val detail: String? = null)

/** What someone typing [text] could mean: an ingredient with exactly that name, then every kind of it, then others like it. */
fun haveOptions(text: String, usable: List<IngredientDto>, haves: List<Have>): List<HaveOption> {
    val typed = text.trim().lowercase()
    if (typed.isEmpty()) return emptyList()
    fun List<IngredientDto>.toOptions() = map { HaveOption(Have.One(it.id), it.name) }.filter { it.have !in haves }
    val single = bestMatches(usable, typed, name = { it.name }, score = { it.usageCount.toDouble() }).toOptions()
    val any = Have.Any(typed)
    val kinds = if (any in haves) emptyList() else any.covers(usable)
    if (kinds.size < 2) return (single + kinds.toOptions()).distinct() // "Leeks" is only found as a kind of leek.
    val forms = nameForms(typed)
    val (exact, others) = single.partition { it.label.lowercase() in forms }
    return exact + HaveOption(any, "Any $typed", shortList(kinds.map { it.name }, 3)) + others
}

/** "cream, thyme, stock and 3 more" */
fun shortList(names: List<String>, max: Int = 4): String =
    if (names.size <= max + 1) names.joinToString(", ") else "${names.take(max).joinToString(", ")} and ${names.size - max} more"

/** The ingredients with [text] in their name, for each recipe that uses any. */
fun recipesWithIngredient(text: String, uses: List<RecipeUses>, ingredients: List<IngredientDto>): Map<Long, List<String>> {
    val term = text.trim()
    if (term.isEmpty()) return emptyMap()
    val found = ingredients.filter { i -> listOfNotNull(i.name, i.pluralName).any { it.contains(term, ignoreCase = true) } }.associate { it.id to it.name }
    return uses.associate { its -> its.recipeId to its.all.mapNotNull { found[it] } }.filterValues { it.isNotEmpty() }
}
