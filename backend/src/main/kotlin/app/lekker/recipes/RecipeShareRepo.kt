package app.lekker.recipes

import app.lekker.auth.Passwords
import app.lekker.auth.Tokens
import app.lekker.core.badRequest
import app.lekker.core.notFound
import app.lekker.core.now
import app.lekker.core.unauthorized
import app.lekker.household.Households
import app.lekker.plan.recipeHistory
import org.jetbrains.exposed.v1.core.JoinType
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.inSubQuery
import org.jetbrains.exposed.v1.jdbc.JdbcTransaction
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.insertIgnore
import org.jetbrains.exposed.v1.jdbc.select
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update
import java.security.MessageDigest
import java.time.LocalDate

/** The recipe a share link opens, and the household it belongs to. */
data class ShareTarget(val householdId: Long, val recipeId: Long, val showNotes: Boolean, val showComments: Boolean, val allowPdf: Boolean)

private fun JdbcTransaction.requireRecipe(householdId: Long, id: Long) {
    if (Recipes.selectAll().where { (Recipes.id eq id) and (Recipes.householdId eq householdId) }.empty()) notFound("Recipe not found")
}

fun JdbcTransaction.recipeShare(householdId: Long, recipeId: Long): RecipeShare {
    requireRecipe(householdId, recipeId)
    val s = RecipeShares.selectAll().where { RecipeShares.recipeId eq recipeId }.singleOrNull() ?: return RecipeShare()
    return RecipeShare(
        token = s[RecipeShares.token],
        hasPassword = s[RecipeShares.passwordHash] != null,
        showNotes = s[RecipeShares.showNotes],
        showComments = s[RecipeShares.showComments],
        allowPdf = s[RecipeShares.allowPdf],
    )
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

/** A 400 for a password a link can't have. */
fun checkSharePassword(password: String) {
    if (password.length < 4) badRequest("Use at least 4 characters for the password")
    if (!Passwords.fits(password)) badRequest("That password is too long")
}

/** Changes what a link shows. A password in [input] is replaced by [newHash], its hash, or taken off when that's null. */
fun JdbcTransaction.changeRecipeShare(householdId: Long, recipeId: Long, input: RecipeShareInput, newHash: String?): RecipeShare {
    if (recipeShare(householdId, recipeId).token == null) notFound("This recipe isn't shared")
    RecipeShares.update({ RecipeShares.recipeId eq recipeId }) {
        // Always sets something, as an update with no columns is an error.
        it[RecipeShares.recipeId] = recipeId
        input.showNotes?.let { on -> it[showNotes] = on }
        input.showComments?.let { on -> it[showComments] = on }
        input.allowPdf?.let { on -> it[allowPdf] = on }
        if (input.password != null) {
            it[passwordHash] = newHash
            it[accessKey] = newHash?.let { Tokens.newToken() }
        }
    }
    return recipeShare(householdId, recipeId)
}

fun JdbcTransaction.unshareRecipe(householdId: Long, recipeId: Long) {
    requireRecipe(householdId, recipeId)
    RecipeShares.deleteWhere { RecipeShares.recipeId eq recipeId }
}

/** Ends the links someone made, once they're out of the household. */
fun JdbcTransaction.unshareRecipesOf(householdId: Long, userId: Long) {
    val recipes = Recipes.select(Recipes.id).where { Recipes.householdId eq householdId }
    RecipeShares.deleteWhere { (createdBy eq userId) and (recipeId inSubQuery recipes) }
}

private fun JdbcTransaction.shareRow(token: String): ResultRow =
    RecipeShares.join(Recipes, JoinType.INNER, RecipeShares.recipeId, Recipes.id)
        .selectAll().where { RecipeShares.token eq token }.singleOrNull()
        ?: notFound("This recipe isn't shared any more")

/** What a link opens. A 401 when it needs a password and [accessKey] isn't the one for it. */
fun JdbcTransaction.shareTarget(token: String, accessKey: String?): ShareTarget {
    val s = shareRow(token)
    val needed = s[RecipeShares.accessKey]
    if (needed != null && !MessageDigest.isEqual(needed.toByteArray(), accessKey.orEmpty().toByteArray())) {
        unauthorized("This recipe needs a password")
    }
    return ShareTarget(
        householdId = s[Recipes.householdId],
        recipeId = s[Recipes.id].value,
        showNotes = s[RecipeShares.showNotes],
        showComments = s[RecipeShares.showComments],
        allowPdf = s[RecipeShares.allowPdf],
    )
}

/** A link's password hash and the key it unlocks, or null when it has no password. */
fun JdbcTransaction.shareLock(token: String): Pair<String, String>? {
    val s = shareRow(token)
    return (s[RecipeShares.passwordHash] ?: return null) to (s[RecipeShares.accessKey] ?: return null)
}

fun JdbcTransaction.sharedRecipe(token: String, accessKey: String?): SharedRecipe {
    val (householdId, recipeId, showNotes, showComments, allowPdf) = shareTarget(token, accessKey)
    val r = getRecipe(householdId, recipeId)
    val household = Households.select(Households.unitSystem, Households.ovenScale).where { Households.id eq householdId }.single()
    return SharedRecipe(
        name = r.name,
        description = r.description,
        servings = r.servings,
        prepMinutes = r.prepMinutes,
        cookMinutes = r.cookMinutes,
        totalMinutes = r.totalMinutes,
        sourceUrl = r.sourceUrl,
        notes = r.notes.takeIf { showNotes },
        photoIds = r.photoIds,
        ingredients = r.ingredients.map {
            SharedIngredient(it.id, it.ingredientId, it.name, it.pluralName, it.amount, it.unit, it.note, it.section, it.optional)
        },
        steps = r.steps,
        comments = if (showComments) comments(householdId, recipeId) else null,
        allowPdf = allowPdf,
        unitSystem = household[Households.unitSystem],
        ovenScale = household[Households.ovenScale],
    )
}

private fun JdbcTransaction.comments(householdId: Long, recipeId: Long): List<SharedComment> =
    recipeHistory(householdId, recipeId, LocalDate.now())
        .filter { it.comment != null || it.photoIds.isNotEmpty() }
        .map { SharedComment(it.date, it.comment, it.photoIds) }

/** The household whose photo this is, when the shared recipe shows it. Any other photo is a 404. */
fun JdbcTransaction.sharedPhotoHousehold(token: String, accessKey: String?, photoId: Long): Long {
    val (householdId, recipeId, _, showComments) = shareTarget(token, accessKey)
    val shown = !RecipePhotos.selectAll().where { (RecipePhotos.recipeId eq recipeId) and (RecipePhotos.photoId eq photoId) }.empty() ||
        !RecipeSteps.selectAll().where { (RecipeSteps.recipeId eq recipeId) and (RecipeSteps.photoId eq photoId) }.empty() ||
        showComments && comments(householdId, recipeId).any { photoId in it.photoIds }
    return if (shown) householdId else notFound()
}
