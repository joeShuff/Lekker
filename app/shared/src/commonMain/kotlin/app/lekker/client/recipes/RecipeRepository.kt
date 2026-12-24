package app.lekker.client.recipes

import app.lekker.client.data.Cache
import app.lekker.client.data.Cached
import app.lekker.recipes.RecipeSummary

/** The recipe part of the server's API. */
class RecipeRepository(private val cache: Cache) {
    fun all(): Cached<List<RecipeSummary>> = cache.of("/api/recipes", "recipes")
}
