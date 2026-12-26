package app.lekker.client.recipes.data

import app.lekker.client.data.Cache
import app.lekker.client.data.Cached
import app.lekker.client.recipes.domain.RecipeRepository
import app.lekker.recipes.RecipeSummary

/** The recipe part of the server's API. */
class RecipeRepositoryImpl(private val cache: Cache) : RecipeRepository {
    override fun all(): Cached<List<RecipeSummary>> = cache.of("/api/recipes", "recipes")
}
