package app.lekker.recipes

import app.lekker.core.MAX_ATTACHED
import app.lekker.core.MAX_NAME
import app.lekker.core.MAX_TEXT
import app.lekker.core.badRequest
import app.lekker.core.checkAmount
import app.lekker.core.checkCount
import app.lekker.core.checkLength
import app.lekker.core.checkMinutes
import app.lekker.core.iso
import app.lekker.core.notFound
import app.lekker.core.now
import app.lekker.household.Users
import app.lekker.ingredients.Ingredients
import app.lekker.ingredients.findOrCreateIngredient
import app.lekker.photos.Photos
import app.lekker.units.IngredientLineParser.MAX_LINE
import app.lekker.units.Units
import org.jetbrains.exposed.v1.core.JoinType
import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.count
import org.jetbrains.exposed.v1.core.countDistinct
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.inList
import org.jetbrains.exposed.v1.core.isNotNull
import org.jetbrains.exposed.v1.jdbc.JdbcTransaction
import org.jetbrains.exposed.v1.jdbc.batchInsert
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.insertAndGetId
import org.jetbrains.exposed.v1.jdbc.select
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update

private fun total(prep: Int?, cook: Int?) = if (prep == null && cook == null) null else (prep ?: 0) + (cook ?: 0)

const val RECIPES = "recipes"

fun JdbcTransaction.listRecipes(householdId: Long): List<RecipeSummary> {
    val rows = Recipes.selectAll().where { Recipes.householdId eq householdId }
        .orderBy(Recipes.name to SortOrder.ASC).toList()
    val ids = rows.map { it[Recipes.id].value }
    if (ids.isEmpty()) return emptyList()
    val tags = RecipeTags.selectAll().where { RecipeTags.recipeId inList ids }
        .groupBy({ it[RecipeTags.recipeId] }, { it[RecipeTags.tag] })
    val covers = RecipePhotos.selectAll().where { RecipePhotos.recipeId inList ids }
        .orderBy(RecipePhotos.position to SortOrder.ASC)
        .groupBy({ it[RecipePhotos.recipeId] }, { it[RecipePhotos.photoId] })
    return rows.map {
        val id = it[Recipes.id].value
        RecipeSummary(
            id = id,
            name = it[Recipes.name],
            description = it[Recipes.description],
            coverPhotoId = covers[id]?.firstOrNull(),
            servings = it[Recipes.servings],
            totalMinutes = total(it[Recipes.prepMinutes], it[Recipes.cookMinutes]),
            tags = tags[id]?.sorted() ?: emptyList(),
            updatedAt = it[Recipes.updatedAt].iso(),
        )
    }
}

fun JdbcTransaction.getRecipe(householdId: Long, id: Long): RecipeDetail {
    val r = Recipes.join(Users, JoinType.LEFT, Recipes.createdBy, Users.id).selectAll()
        .where { (Recipes.id eq id) and (Recipes.householdId eq householdId) }
        .singleOrNull() ?: notFound("Recipe not found")
    val ingredients = RecipeIngredients.join(Ingredients, JoinType.INNER, RecipeIngredients.ingredientId, Ingredients.id)
        .join(Recipes, JoinType.LEFT, RecipeIngredients.madeFromRecipeId, Recipes.id)
        .selectAll().where { RecipeIngredients.recipeId eq id }
        .orderBy(RecipeIngredients.position to SortOrder.ASC)
        .map {
            RecipeIngredientDto(
                id = it[RecipeIngredients.id].value,
                ingredientId = it[RecipeIngredients.ingredientId],
                name = it[Ingredients.name],
                pluralName = it[Ingredients.pluralName],
                categoryId = it[Ingredients.categoryId],
                amount = it[RecipeIngredients.amount],
                unit = it[RecipeIngredients.unit],
                note = it[RecipeIngredients.note],
                section = it[RecipeIngredients.section],
                optional = it[RecipeIngredients.optional],
                madeFrom = it[RecipeIngredients.madeFromRecipeId]?.let { from ->
                    MadeFrom(from, it[Recipes.name], it[RecipeIngredients.madeFromServings] ?: it[Recipes.servings].toDouble())
                },
            )
        }
    val steps = RecipeSteps.selectAll().where { RecipeSteps.recipeId eq id }
        .orderBy(RecipeSteps.position to SortOrder.ASC)
        .map { RecipeStepDto(it[RecipeSteps.id].value, it[RecipeSteps.text], it[RecipeSteps.minutes], it[RecipeSteps.photoId]) }
    val tags = RecipeTags.select(RecipeTags.tag).where { RecipeTags.recipeId eq id }.map { it[RecipeTags.tag] }.sorted()
    val photos = RecipePhotos.selectAll().where { RecipePhotos.recipeId eq id }
        .orderBy(RecipePhotos.position to SortOrder.ASC).map { it[RecipePhotos.photoId] }
    return RecipeDetail(
        id = id,
        name = r[Recipes.name],
        description = r[Recipes.description],
        servings = r[Recipes.servings],
        prepMinutes = r[Recipes.prepMinutes],
        cookMinutes = r[Recipes.cookMinutes],
        totalMinutes = total(r[Recipes.prepMinutes], r[Recipes.cookMinutes]),
        sourceUrl = r[Recipes.sourceUrl],
        notes = r[Recipes.notes],
        tags = tags,
        photoIds = photos,
        ingredients = ingredients,
        steps = steps,
        createdBy = r.getOrNull(Users.displayName),
        createdAt = r[Recipes.createdAt].iso(),
        updatedAt = r[Recipes.updatedAt].iso(),
    )
}

private fun String?.clean() = this?.trim()?.ifBlank { null }

/** The most ingredients and steps a recipe can have. */
const val MAX_LINES = 500
const val MAX_STEPS = 200

/** Keeps every part of a recipe to a size that's quick to search, print and add up. */
private fun checkSize(input: RecipeInput) {
    checkLength(input.name, MAX_NAME, "The name")
    checkLength(input.description, MAX_TEXT, "The description")
    checkLength(input.notes, MAX_TEXT, "The notes")
    checkLength(input.sourceUrl, MAX_TEXT, "The link")
    if (input.ingredients.size > MAX_LINES) badRequest("A recipe can have up to $MAX_LINES ingredients")
    if (input.steps.size > MAX_STEPS) badRequest("A recipe can have up to $MAX_STEPS steps")
    if (input.tags.size > MAX_LINES) badRequest("That's too many tags")
    checkCount(input.photoIds, MAX_ATTACHED, "photos")
    input.tags.forEach { checkLength(it, MAX_NAME, "A tag") }
    input.steps.forEach { checkLength(it.text, MAX_TEXT, "A step") }
    input.ingredients.forEach {
        checkLength(it.name, MAX_LINE, "An ingredient's name")
        checkLength(it.note, MAX_TEXT, "An ingredient's note")
        checkLength(it.section, MAX_TEXT, "A section's name")
        checkAmount(it.amount)
    }
}

private fun JdbcTransaction.validate(householdId: Long, input: RecipeInput, id: Long?) {
    if (input.name.isBlank()) badRequest("Give the recipe a name")
    checkSize(input)
    if (input.servings !in 1..1000) badRequest("Servings must be between 1 and 1000")
    (listOf(input.prepMinutes, input.cookMinutes) + input.steps.map { it.minutes }).forEach(::checkMinutes)
    input.ingredients.forEach {
        if (it.ingredientId == null && it.name.isNullOrBlank()) badRequest("Every ingredient needs a name")
        if (!Units.isValid(it.unit)) badRequest("Unknown unit ${it.unit}")
    }
    val photoIds = (input.photoIds + input.steps.mapNotNull { it.photoId }).distinct()
    if (photoIds.isNotEmpty()) {
        val owned = Photos.select(Photos.id).where { (Photos.id inList photoIds) and (Photos.householdId eq householdId) }.count()
        if (owned != photoIds.size.toLong()) badRequest("Unknown photo")
    }
    val ingredientIds = input.ingredients.mapNotNull { it.ingredientId }.distinct()
    if (ingredientIds.isNotEmpty()) {
        val owned = Ingredients.select(Ingredients.id)
            .where { (Ingredients.id inList ingredientIds) and (Ingredients.householdId eq householdId) }.count()
        if (owned != ingredientIds.size.toLong()) badRequest("Unknown ingredient")
    }
    validateMadeFrom(householdId, input.ingredients.mapNotNull { it.madeFrom }, id)
}

/** Linked recipes must be the household's own, and can't lead back to the recipe being saved ([id]). */
private fun JdbcTransaction.validateMadeFrom(householdId: Long, links: List<MadeFromInput>, id: Long?) {
    if (links.isEmpty()) return
    if (links.any { it.servings != null && !(it.servings > 0 && it.servings <= 1000) }) badRequest("Servings must be more than 0 and up to 1000")
    val linked = links.map { it.recipeId }.toSet()
    if (id != null && id in linked) badRequest("A recipe can't be an ingredient of itself")
    val names = Recipes.select(Recipes.id, Recipes.name)
        .where { (Recipes.id inList linked) and (Recipes.householdId eq householdId) }
        .associate { it[Recipes.id].value to it[Recipes.name] }
    if (names.size != linked.size) badRequest("Unknown recipe")
    if (id == null) return
    val madeFrom = RecipeIngredients.join(Recipes, JoinType.INNER, RecipeIngredients.recipeId, Recipes.id)
        .select(RecipeIngredients.recipeId, RecipeIngredients.madeFromRecipeId)
        .where { (Recipes.householdId eq householdId) and RecipeIngredients.madeFromRecipeId.isNotNull() }
        .groupBy({ it[RecipeIngredients.recipeId] }, { it[RecipeIngredients.madeFromRecipeId]!! })
    // Kept between links, so each recipe is only looked at once however many of them lead to it.
    val seen = mutableSetOf<Long>()
    for ((start, name) in names) {
        var next = listOf(start).filter { seen.add(it) }
        while (next.isNotEmpty()) next = next.flatMap { madeFrom[it].orEmpty() }.filter { seen.add(it) }
        if (id in seen) badRequest("$name already uses this recipe")
    }
}

/** Creates a recipe, or replaces one when [id] is given. Returns its id. */
fun JdbcTransaction.saveRecipe(householdId: Long, userId: Long?, input: RecipeInput, id: Long? = null): Long {
    validate(householdId, input, id)
    val recipeId = if (id == null) {
        Recipes.insertAndGetId {
            it[Recipes.householdId] = householdId
            it[createdBy] = userId
            it[createdAt] = now()
            it[updatedAt] = now()
            it[name] = input.name.trim()
            it[description] = input.description.clean()
            it[servings] = input.servings
            it[prepMinutes] = input.prepMinutes
            it[cookMinutes] = input.cookMinutes
            it[sourceUrl] = input.sourceUrl.clean()
            it[notes] = input.notes.clean()
        }.value
    } else {
        val n = Recipes.update({ (Recipes.id eq id) and (Recipes.householdId eq householdId) }) {
            it[updatedAt] = now()
            it[name] = input.name.trim()
            it[description] = input.description.clean()
            it[servings] = input.servings
            it[prepMinutes] = input.prepMinutes
            it[cookMinutes] = input.cookMinutes
            it[sourceUrl] = input.sourceUrl.clean()
            it[notes] = input.notes.clean()
        }
        if (n == 0) notFound("Recipe not found")
        RecipeTags.deleteWhere { RecipeTags.recipeId eq id }
        RecipePhotos.deleteWhere { RecipePhotos.recipeId eq id }
        RecipeSteps.deleteWhere { RecipeSteps.recipeId eq id }
        RecipeIngredients.deleteWhere { RecipeIngredients.recipeId eq id }
        id
    }

    val tags = input.tags.map { it.trim().lowercase() }.filter { it.isNotEmpty() }.distinct()
    RecipeTags.batchInsert(tags) { t ->
        this[RecipeTags.recipeId] = recipeId
        this[RecipeTags.tag] = t
    }
    RecipePhotos.batchInsert(input.photoIds.distinct().withIndex()) { (i, p) ->
        this[RecipePhotos.recipeId] = recipeId
        this[RecipePhotos.photoId] = p
        this[RecipePhotos.position] = i
    }
    val lines = input.ingredients.map { line ->
        line.ingredientId ?: findOrCreateIngredient(householdId, line.name!!, line.unit)
    }
    // Steps can link to this recipe's ingredients by name; store those links by ingredient id.
    val linkable = if (lines.isEmpty()) emptyList() else
        Ingredients.select(Ingredients.id, Ingredients.name, Ingredients.pluralName).where { Ingredients.id inList lines }
            .associateBy { it[Ingredients.id].value }
            .let { rows -> lines.distinct().mapNotNull { id -> rows[id]?.let { StepLinks.Line(id, it[Ingredients.name], it[Ingredients.pluralName]) } } }
    RecipeSteps.batchInsert(input.steps.filter { it.text.isNotBlank() || it.photoId != null }.withIndex()) { (i, s) ->
        this[RecipeSteps.recipeId] = recipeId
        this[RecipeSteps.position] = i
        this[RecipeSteps.text] = StepLinks.resolve(s.text.trim(), linkable)
        this[RecipeSteps.minutes] = s.minutes
        this[RecipeSteps.photoId] = s.photoId
    }
    RecipeIngredients.batchInsert(input.ingredients.zip(lines).withIndex()) { (i, pair) ->
        val (line, ingredientId) = pair
        this[RecipeIngredients.recipeId] = recipeId
        this[RecipeIngredients.position] = i
        this[RecipeIngredients.ingredientId] = ingredientId
        this[RecipeIngredients.amount] = line.amount
        this[RecipeIngredients.unit] = line.unit
        this[RecipeIngredients.note] = line.note.clean()
        this[RecipeIngredients.section] = line.section.clean()
        this[RecipeIngredients.optional] = line.optional
        this[RecipeIngredients.madeFromRecipeId] = line.madeFrom?.recipeId
        this[RecipeIngredients.madeFromServings] = line.madeFrom?.servings
    }
    return recipeId
}

/** The parts of a recipe that an edit changed, apart from its name. */
fun changedParts(before: RecipeDetail, after: RecipeDetail): List<String> = buildList {
    // Every save writes the lines afresh, so their ids say nothing.
    fun RecipeDetail.lines() = ingredients.map { it.copy(id = 0) }
    fun RecipeDetail.method() = steps.map { it.copy(id = 0) }
    if (before.description != after.description) add("description")
    if (before.servings != after.servings) add("servings")
    if (before.prepMinutes != after.prepMinutes || before.cookMinutes != after.cookMinutes) add("times")
    if (before.lines() != after.lines()) add("ingredients")
    if (before.method() != after.method()) add("steps")
    if (before.notes != after.notes) add("notes")
    if (before.tags.toSet() != after.tags.toSet()) add("tags")
    if (before.photoIds != after.photoIds) add("photos")
    if (before.sourceUrl != after.sourceUrl) add("source")
}

fun JdbcTransaction.deleteRecipe(householdId: Long, id: Long) {
    val n = Recipes.deleteWhere { (Recipes.id eq id) and (Recipes.householdId eq householdId) }
    if (n == 0) notFound("Recipe not found")
}

/** One ingredient of a recipe, and the recipe it's made from if there is one. */
data class UsedIngredient(val ingredientId: Long, val optional: Boolean, val madeFrom: Long?)

/** The ingredients of every recipe that has any, in the order each recipe lists them. */
fun JdbcTransaction.usedIngredients(householdId: Long): Map<Long, List<UsedIngredient>> =
    RecipeIngredients.join(Recipes, JoinType.INNER, RecipeIngredients.recipeId, Recipes.id)
        .select(RecipeIngredients.recipeId, RecipeIngredients.ingredientId, RecipeIngredients.optional, RecipeIngredients.madeFromRecipeId)
        .where { Recipes.householdId eq householdId }
        .orderBy(RecipeIngredients.recipeId to SortOrder.ASC, RecipeIngredients.position to SortOrder.ASC)
        .groupBy({ it[RecipeIngredients.recipeId] }) {
            UsedIngredient(it[RecipeIngredients.ingredientId], it[RecipeIngredients.optional], it[RecipeIngredients.madeFromRecipeId])
        }

/** Far more than any recipe book needs, but recipes made from each other can add up without end. */
private const val MAX_MADE_LINES = 500_000

/**
 * What each recipe uses. What it takes to make an ingredient from another recipe comes last, as optional: it could be
 * bought instead.
 */
fun recipeUses(lines: Map<Long, List<UsedIngredient>>): List<RecipeUses> {
    var left = MAX_MADE_LINES
    return lines.map { (id, own) ->
        val cooked = linkedSetOf(id)
        var next = listOf(id)
        while (next.isNotEmpty() && left > 0) {
            next = next.flatMap { lines[it].orEmpty() }.also { left -= it.size }.mapNotNull { it.madeFrom }.filter { cooked.add(it) }
        }
        val (optional, needed) = own.partition { it.optional }
        val neededIds = needed.map { it.ingredientId }.distinct()
        val optionalIds = optional.map { it.ingredientId }.distinct() - neededIds.toSet()
        val forMaking = (cooked - id).flatMap { lines[it].orEmpty() }.map { it.ingredientId }.distinct() - neededIds.toSet() - optionalIds.toSet()
        RecipeUses(id, neededIds, optionalIds + forMaking, forMaking)
    }
}

/** Each recipe's ingredient names, lower case, for searching. */
fun JdbcTransaction.recipeIngredientNames(householdId: Long): Map<Long, List<String>> =
    RecipeIngredients.join(Ingredients, JoinType.INNER, RecipeIngredients.ingredientId, Ingredients.id)
        .select(RecipeIngredients.recipeId, Ingredients.name)
        .where { Ingredients.householdId eq householdId }
        .groupBy({ it[RecipeIngredients.recipeId] }, { it[Ingredients.name].lowercase() })

fun JdbcTransaction.recipeTags(householdId: Long): List<TagCount> {
    val c = RecipeTags.recipeId.count()
    return RecipeTags.join(Recipes, JoinType.INNER, RecipeTags.recipeId, Recipes.id)
        .select(RecipeTags.tag, c).where { Recipes.householdId eq householdId }
        .groupBy(RecipeTags.tag)
        .map { TagCount(it[RecipeTags.tag], it[c].toInt()) }
        .sortedWith(compareByDescending<TagCount> { it.count }.thenBy { it.tag })
}

/** How many recipes use each ingredient. */
fun JdbcTransaction.recipeIngredientUsage(householdId: Long): Map<Long, Int> {
    val c = RecipeIngredients.recipeId.countDistinct()
    return RecipeIngredients.join(Recipes, JoinType.INNER, RecipeIngredients.recipeId, Recipes.id)
        .select(RecipeIngredients.ingredientId, c).where { Recipes.householdId eq householdId }
        .groupBy(RecipeIngredients.ingredientId)
        .associate { it[RecipeIngredients.ingredientId] to it[c].toInt() }
}
