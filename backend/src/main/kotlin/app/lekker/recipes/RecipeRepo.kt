package app.lekker.recipes

import app.lekker.core.badRequest
import app.lekker.core.iso
import app.lekker.core.notFound
import app.lekker.core.now
import app.lekker.household.Users
import app.lekker.ingredients.Ingredients
import app.lekker.ingredients.findOrCreateIngredient
import app.lekker.photos.Photos
import app.lekker.units.Units
import org.jetbrains.exposed.v1.core.JoinType
import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.count
import org.jetbrains.exposed.v1.core.countDistinct
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.inList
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

private fun JdbcTransaction.validate(householdId: Long, input: RecipeInput) {
    if (input.name.isBlank()) badRequest("Give the recipe a name")
    if (input.servings !in 1..1000) badRequest("Servings must be between 1 and 1000")
    if ((input.prepMinutes ?: 0) < 0 || (input.cookMinutes ?: 0) < 0) badRequest("Times can't be negative")
    input.ingredients.forEach {
        if (it.ingredientId == null && it.name.isNullOrBlank()) badRequest("Every ingredient needs a name")
        if (!Units.isValid(it.unit)) badRequest("Unknown unit ${it.unit}")
        if (it.amount != null && it.amount < 0) badRequest("Amounts can't be negative")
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
}

/** Creates a recipe, or replaces one when [id] is given. Returns its id. */
fun JdbcTransaction.saveRecipe(householdId: Long, userId: Long?, input: RecipeInput, id: Long? = null): Long {
    validate(householdId, input)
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
    }
    return recipeId
}

fun JdbcTransaction.deleteRecipe(householdId: Long, id: Long) {
    val n = Recipes.deleteWhere { (Recipes.id eq id) and (Recipes.householdId eq householdId) }
    if (n == 0) notFound("Recipe not found")
}

/** The ingredients of every recipe that has any, in the order each recipe lists them. */
fun JdbcTransaction.recipeUses(householdId: Long): List<RecipeUses> =
    RecipeIngredients.join(Recipes, JoinType.INNER, RecipeIngredients.recipeId, Recipes.id)
        .select(RecipeIngredients.recipeId, RecipeIngredients.ingredientId, RecipeIngredients.optional)
        .where { Recipes.householdId eq householdId }
        .orderBy(RecipeIngredients.recipeId to SortOrder.ASC, RecipeIngredients.position to SortOrder.ASC)
        .groupBy { it[RecipeIngredients.recipeId] }
        .map { (id, lines) ->
            val (optional, needed) = lines.partition { it[RecipeIngredients.optional] }
            val neededIds = needed.map { it[RecipeIngredients.ingredientId] }.distinct()
            RecipeUses(id, neededIds, optional.map { it[RecipeIngredients.ingredientId] }.distinct() - neededIds.toSet())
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
