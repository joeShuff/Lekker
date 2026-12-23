package app.lekker.recipes

import app.lekker.auth.Tokens
import app.lekker.core.notFound
import app.lekker.core.now
import app.lekker.household.Households
import org.jetbrains.exposed.v1.core.JoinType
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.JdbcTransaction
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.insertIgnore
import org.jetbrains.exposed.v1.jdbc.select
import org.jetbrains.exposed.v1.jdbc.selectAll

/** The recipe a share link opens, and the household it belongs to. */
data class ShareTarget(val householdId: Long, val recipeId: Long)

private fun JdbcTransaction.requireRecipe(householdId: Long, id: Long) {
    if (Recipes.selectAll().where { (Recipes.id eq id) and (Recipes.householdId eq householdId) }.empty()) notFound("Recipe not found")
}

fun JdbcTransaction.recipeShare(householdId: Long, recipeId: Long): RecipeShare {
    requireRecipe(householdId, recipeId)
    return RecipeShare(RecipeShares.selectAll().where { RecipeShares.recipeId eq recipeId }.singleOrNull()?.get(RecipeShares.token))
}

/** Makes the recipe's link, or keeps the one it has. */
fun JdbcTransaction.shareRecipe(householdId: Long, userId: Long, recipeId: Long): RecipeShare {
    requireRecipe(householdId, recipeId)
    RecipeShares.insertIgnore {
        it[RecipeShares.recipeId] = recipeId
        it[token] = Tokens.newToken(16)
        it[createdBy] = userId
        it[createdAt] = now()
    }
    return recipeShare(householdId, recipeId)
}

fun JdbcTransaction.unshareRecipe(householdId: Long, recipeId: Long) {
    requireRecipe(householdId, recipeId)
    RecipeShares.deleteWhere { RecipeShares.recipeId eq recipeId }
}

fun JdbcTransaction.shareTarget(token: String): ShareTarget =
    RecipeShares.join(Recipes, JoinType.INNER, RecipeShares.recipeId, Recipes.id)
        .select(Recipes.id, Recipes.householdId).where { RecipeShares.token eq token }
        .singleOrNull()?.let { ShareTarget(it[Recipes.householdId], it[Recipes.id].value) }
        ?: notFound("This recipe isn't shared any more")

fun JdbcTransaction.sharedRecipe(token: String): SharedRecipe {
    val (householdId, recipeId) = shareTarget(token)
    val r = getRecipe(householdId, recipeId)
    val unitSystem = Households.select(Households.unitSystem).where { Households.id eq householdId }.single()[Households.unitSystem]
    return SharedRecipe(
        name = r.name,
        description = r.description,
        servings = r.servings,
        prepMinutes = r.prepMinutes,
        cookMinutes = r.cookMinutes,
        totalMinutes = r.totalMinutes,
        sourceUrl = r.sourceUrl,
        notes = r.notes,
        photoIds = r.photoIds,
        ingredients = r.ingredients.map {
            SharedIngredient(it.id, it.ingredientId, it.name, it.pluralName, it.amount, it.unit, it.note, it.section, it.optional)
        },
        steps = r.steps,
        unitSystem = unitSystem,
    )
}

/** The household whose photo this is, when the shared recipe shows it. Any other photo is a 404. */
fun JdbcTransaction.sharedPhotoHousehold(token: String, photoId: Long): Long {
    val (householdId, recipeId) = shareTarget(token)
    val shown = !RecipePhotos.selectAll().where { (RecipePhotos.recipeId eq recipeId) and (RecipePhotos.photoId eq photoId) }.empty() ||
        !RecipeSteps.selectAll().where { (RecipeSteps.recipeId eq recipeId) and (RecipeSteps.photoId eq photoId) }.empty()
    return if (shown) householdId else notFound()
}
