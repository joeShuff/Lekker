package app.lekker.imports

import app.lekker.auth.Ctx
import app.lekker.core.EventBus
import app.lekker.core.badRequest
import app.lekker.core.db
import app.lekker.ingredients.CATEGORIES
import app.lekker.ingredients.INGREDIENTS
import app.lekker.photos.PhotoService
import app.lekker.recipes.RECIPES
import app.lekker.recipes.RecipeDetail
import app.lekker.recipes.getRecipe
import app.lekker.recipes.saveRecipe
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import java.io.File
import java.net.URI

@Serializable
data class UrlImportRequest(val url: String)

const val MAX_IMPORT_BYTES = 1024L * 1024 * 1024

/** Brings recipes in from outside: a Tandoor export file or a recipe web page. */
class ImportService(private val events: EventBus, private val photos: PhotoService) {
    suspend fun tandoor(ctx: Ctx, zip: File): ImportResult {
        val result = withContext(Dispatchers.IO) {
            runCatching { importTandoor(ctx.householdId, ctx.userId, zip, photos) { block -> db(block) } }
                .getOrElse { badRequest("Couldn't read that file: ${it.message}") }
        }
        events.publish(ctx.householdId, RECIPES)
        events.publish(ctx.householdId, INGREDIENTS)
        events.publish(ctx.householdId, CATEGORIES)
        return result
    }

    /** Scrapes a recipe page into a new recipe, with its photo when there is one. Returns the recipe. */
    suspend fun url(ctx: Ctx, url: String): RecipeDetail {
        val scraped = withContext(Dispatchers.IO) { UrlImport.scrape(url) }
        val photoId = scraped.imageUrl?.let { img ->
            withContext(Dispatchers.IO) {
                runCatching {
                    val (bytes, type) = UrlImport.fetch(UrlImport.checkUrl(URI(img).toString()), 15 * 1024 * 1024)
                    photos.save(ctx.householdId, ctx.userId, bytes, type)
                }.getOrNull()
            }
        }
        val recipe = db {
            val id = saveRecipe(ctx.householdId, ctx.userId, scraped.input.copy(photoIds = listOfNotNull(photoId)))
            getRecipe(ctx.householdId, id)
        }
        events.publish(ctx.householdId, RECIPES, recipe.id)
        events.publish(ctx.householdId, INGREDIENTS)
        return recipe
    }
}
