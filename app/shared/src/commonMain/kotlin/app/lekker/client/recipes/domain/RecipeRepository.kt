package app.lekker.client.recipes.domain

import app.lekker.client.domain.Fetched
import app.lekker.recipes.RecipeDetail
import app.lekker.recipes.RecipeSummary
import app.lekker.recipes.TagCount

/** The household's recipes. */
interface RecipeRepository {
    fun all(): Fetched<List<RecipeSummary>>

    fun one(id: Long): Fetched<RecipeDetail>

    fun tags(): Fetched<List<TagCount>>

    suspend fun remove(id: Long)
}
