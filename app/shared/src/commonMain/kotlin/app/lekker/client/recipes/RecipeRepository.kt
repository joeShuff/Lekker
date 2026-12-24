package app.lekker.client.recipes

import app.lekker.client.data.Cache
import app.lekker.client.data.Cached
import app.lekker.client.data.LekkerApi
import app.lekker.client.data.LiveUpdates
import app.lekker.recipes.RecipeDetail
import app.lekker.recipes.RecipeInput
import app.lekker.recipes.RecipeShare
import app.lekker.recipes.RecipeShareInput
import app.lekker.recipes.RecipeSummary
import app.lekker.recipes.TagCount

private const val TOPIC = "recipes"

/** The recipe part of the server's API. */
class RecipeRepository(private val cache: Cache, private val api: LekkerApi, private val live: LiveUpdates) {
    fun all(): Cached<List<RecipeSummary>> = cache.of("/api/recipes", TOPIC)

    fun one(id: Long): Cached<RecipeDetail> = cache.of("/api/recipes/$id", TOPIC)

    fun tags(): Cached<List<TagCount>> = cache.of("/api/recipe-tags", TOPIC)

    /** Saves a new recipe, or the one with this [id]. Its ingredients may be new to the library. */
    suspend fun save(id: Long?, input: RecipeInput): RecipeDetail {
        val saved: RecipeDetail = if (id == null) api.post("/api/recipes", input) else api.put("/api/recipes/$id", input)
        live.changed(TOPIC)
        live.changed("ingredients")
        return saved
    }

    suspend fun remove(id: Long) {
        api.delete("/api/recipes/$id")
        live.changed(TOPIC)
    }

    /** A PDF of it, for so many [servings]. */
    suspend fun pdf(id: Long, servings: Int): ByteArray = api.download("/api/recipes/$id/pdf?servings=$servings")

    /** Its public link, without a token while it isn't shared. Refresh it after changing it. */
    fun share(id: Long): Cached<RecipeShare> = cache.of("/api/recipes/$id/share", TOPIC)

    suspend fun startSharing(id: Long) {
        api.post<RecipeShare, Map<String, String>>("/api/recipes/$id/share", emptyMap())
    }

    suspend fun changeSharing(id: Long, change: RecipeShareInput) {
        api.patch<RecipeShare, RecipeShareInput>("/api/recipes/$id/share", change)
    }

    /** Ends the link for good. */
    suspend fun stopSharing(id: Long) {
        api.delete("/api/recipes/$id/share")
    }
}
