package app.lekker.client.recipes

import app.lekker.client.data.Cache
import app.lekker.client.data.Cached
import app.lekker.client.data.LekkerApi
import app.lekker.client.data.LiveUpdates
import app.lekker.recipes.RecipeDetail
import app.lekker.recipes.RecipeSummary
import app.lekker.recipes.TagCount

private const val TOPIC = "recipes"

/** The recipe part of the server's API. */
class RecipeRepository(private val cache: Cache, private val api: LekkerApi, private val live: LiveUpdates) {
    fun all(): Cached<List<RecipeSummary>> = cache.of("/api/recipes", TOPIC)

    fun one(id: Long): Cached<RecipeDetail> = cache.of("/api/recipes/$id", TOPIC)

    fun tags(): Cached<List<TagCount>> = cache.of("/api/recipe-tags", TOPIC)

    suspend fun remove(id: Long) {
        api.delete("/api/recipes/$id")
        live.changed(TOPIC)
    }
}
