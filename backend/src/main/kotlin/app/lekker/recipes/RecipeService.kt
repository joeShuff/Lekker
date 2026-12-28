package app.lekker.recipes

import app.lekker.auth.Ctx
import app.lekker.auth.Passwords
import app.lekker.core.ApiError
import app.lekker.core.EventBus
import app.lekker.core.GuessLimit
import app.lekker.core.badRequest
import app.lekker.core.db
import app.lekker.core.forbidden
import app.lekker.core.notFound
import app.lekker.history.HouseholdEventDetails
import app.lekker.history.HouseholdEventKind
import app.lekker.history.recordHousehold
import app.lekker.household.householdDetail
import app.lekker.ingredients.INGREDIENTS
import app.lekker.ingredients.IngredientUsage
import app.lekker.photos.PhotoService
import app.lekker.shopping.ItemChange
import io.ktor.http.HttpStatusCode
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

private const val MAX_PDF_SERVINGS = 1000

/** The recipe book. The only way the API and MCP reach this feature's data. */
class RecipeService(private val events: EventBus, private val photos: PhotoService) {
    private val shareGuesses = GuessLimit()
    private val sharePasswords = Semaphore(1)

    /** Making a PDF is heavy and anyone with a link can ask, so they queue rather than slow the household down. */
    private val sharedPdfs = Semaphore(1)
    private val sharedPdfsWaiting = AtomicInteger()

    /** The household's own don't wait behind those, but only a couple are made at once. */
    private val pdfs = Semaphore(2)

    init {
        IngredientUsage.register(RECIPES) { recipeIngredientUsage(it) }
    }

    suspend fun list(ctx: Ctx) = db { listRecipes(ctx.householdId) }

    suspend fun tags(ctx: Ctx) = db { recipeTags(ctx.householdId) }

    suspend fun uses(ctx: Ctx): List<RecipeUses> {
        val lines = db { usedIngredients(ctx.householdId) }
        return withContext(Dispatchers.Default) { recipeUses(lines) }
    }

    suspend fun get(ctx: Ctx, id: Long) = db { getRecipe(ctx.householdId, id) }

    /** The recipe to print or share, scaled to [servings] (its own when null). */
    suspend fun pdf(ctx: Ctx, id: Long, servings: Int?): RecipePdfFile {
        val (recipe, unitSystem) = db { getRecipe(ctx.householdId, id) to householdDetail(ctx.householdId).unitSystem }
        return pdfs.withPermit { renderPdf(ctx.householdId, recipe, unitSystem, servings) }
    }

    private suspend fun renderPdf(householdId: Long, recipe: RecipeDetail, unitSystem: String, servings: Int?): RecipePdfFile {
        if (servings != null && servings !in 1..MAX_PDF_SERVINGS) badRequest("Choose between 1 and $MAX_PDF_SERVINGS servings")
        val files = (listOfNotNull(recipe.photoIds.firstOrNull()) + recipe.steps.mapNotNull { it.photoId }).distinct()
            .mapNotNull { photoId ->
                // A missing photo shouldn't stop the download.
                try {
                    photoId to photos.find(householdId, photoId, thumb = false).first
                } catch (_: ApiError) {
                    null
                }
            }.toMap()
        val bytes = withContext(Dispatchers.Default) { RecipePdf(recipe, servings ?: recipe.servings, unitSystem, files).render() }
        return RecipePdfFile("${recipe.name}.pdf", bytes)
    }

    /** Recipes whose name, description, tags or ingredients contain every word of the query. */
    suspend fun search(ctx: Ctx, query: String?): List<RecipeSummary> {
        val words = query?.lowercase()?.split(Regex("\\s+"))?.filter { it.isNotBlank() } ?: emptyList()
        val (recipes, ingredientNames) = db {
            listRecipes(ctx.householdId) to (if (words.isEmpty()) emptyMap() else recipeIngredientNames(ctx.householdId))
        }
        return recipes.filter { r ->
            val haystack = listOfNotNull(r.name, r.description).joinToString(" ").lowercase() + " " +
                r.tags.joinToString(" ") + " " + (ingredientNames[r.id]?.joinToString(" ") ?: "")
            words.all { it in haystack }
        }
    }

    suspend fun create(ctx: Ctx, input: RecipeInput): RecipeDetail {
        val recipe = db {
            getRecipe(ctx.householdId, saveRecipe(ctx.householdId, ctx.userId, input)).also { recordHousehold(ctx, HouseholdEventKind.RECIPE_ADDED, it.name) }
        }
        changed(ctx, recipe.id)
        return recipe
    }

    suspend fun update(ctx: Ctx, id: Long, input: RecipeInput): RecipeDetail {
        val recipe = db {
            val before = getRecipe(ctx.householdId, id)
            saveRecipe(ctx.householdId, ctx.userId, input, id)
            val after = getRecipe(ctx.householdId, id)
            val details = HouseholdEventDetails(
                changes = if (before.name == after.name) emptyList() else listOf(ItemChange("name", before.name, after.name)),
                parts = changedParts(before, after),
            )
            if (details.changes.isNotEmpty() || details.parts.isNotEmpty()) recordHousehold(ctx, HouseholdEventKind.RECIPE_CHANGED, after.name, details)
            after
        }
        changed(ctx, id)
        return recipe
    }

    suspend fun delete(ctx: Ctx, id: Long) {
        db {
            val name = getRecipe(ctx.householdId, id).name
            deleteRecipe(ctx.householdId, id)
            recordHousehold(ctx, HouseholdEventKind.RECIPE_REMOVED, name)
        }
        changed(ctx, id)
    }

    suspend fun share(ctx: Ctx, id: Long) = db { recipeShare(ctx.householdId, id) }

    /** Gives the recipe a public link, or returns the one it has. */
    suspend fun startSharing(ctx: Ctx, id: Long): RecipeShare {
        val share = db {
            val already = recipeShare(ctx.householdId, id).token != null
            shareRecipe(ctx.householdId, ctx.userId, id).also {
                if (!already) recordHousehold(ctx, HouseholdEventKind.RECIPE_SHARED, getRecipe(ctx.householdId, id).name)
            }
        }
        events.publish(ctx.householdId, RECIPES, id)
        return share
    }

    /** Ends the public link for good: sharing again makes a new one. */
    suspend fun stopSharing(ctx: Ctx, id: Long) {
        db {
            val shared = recipeShare(ctx.householdId, id).token != null
            unshareRecipe(ctx.householdId, id)
            if (shared) recordHousehold(ctx, HouseholdEventKind.RECIPE_UNSHARED, getRecipe(ctx.householdId, id).name)
        }
        events.publish(ctx.householdId, RECIPES, id)
    }

    suspend fun changeShare(ctx: Ctx, id: Long, input: RecipeShareInput): RecipeShare {
        val password = input.password?.ifEmpty { null }
        password?.let(::checkSharePassword)
        // One at a time and outside the transaction, as hashing a password is slow on purpose.
        val hash = password?.let { sharePasswords.withPermit { withContext(Dispatchers.Default) { Passwords.hash(it) } } }
        val share = db { changeRecipeShare(ctx.householdId, id, input, hash) }
        events.publish(ctx.householdId, RECIPES, id)
        return share
    }

    /** The recipe behind a public link as it is now, for anyone who has its [accessKey] if it needs one. */
    suspend fun shared(token: String, accessKey: String?) = db { sharedRecipe(token, accessKey) }

    suspend fun sharedPhotoHousehold(token: String, accessKey: String?, photoId: Long) = db { sharedPhotoHousehold(token, accessKey, photoId) }

    /** The PDF of a shared recipe, with notes only if the link shows them. A 404 when the share doesn't offer one. */
    suspend fun sharedPdf(token: String, accessKey: String?, servings: Int?): RecipePdfFile {
        val (householdId, recipe, unitSystem) = db {
            val target = shareTarget(token, accessKey)
            if (!target.allowPdf) notFound()
            val recipe = getRecipe(target.householdId, target.recipeId)
            Triple(target.householdId, if (target.showNotes) recipe else recipe.copy(notes = null), householdDetail(target.householdId).unitSystem)
        }
        try {
            if (sharedPdfsWaiting.incrementAndGet() > 10) throw ApiError(HttpStatusCode.TooManyRequests, "Lekker is busy. Try again in a minute")
            return sharedPdfs.withPermit { renderPdf(householdId, recipe, unitSystem, servings) }
        } finally {
            sharedPdfsWaiting.decrementAndGet()
        }
    }

    /** Swaps a link's password for its access key. */
    suspend fun unlockShare(token: String, password: String): String {
        val (hash, key) = db { shareLock(token) } ?: badRequest("This recipe doesn't need a password")
        shareGuesses.check(token)
        // Off the request threads and outside the transaction, as checking a password is slow on purpose.
        val right = withContext(Dispatchers.IO) { Passwords.fits(password) && Passwords.verify(password, hash) }
        if (!right) forbidden("That's not the right password")
        shareGuesses.reset(token)
        return key
    }

    /** Saving a recipe can add ingredients to the library, so both refresh. */
    private fun changed(ctx: Ctx, id: Long) {
        events.publish(ctx.householdId, RECIPES, id)
        events.publish(ctx.householdId, INGREDIENTS)
    }
}
