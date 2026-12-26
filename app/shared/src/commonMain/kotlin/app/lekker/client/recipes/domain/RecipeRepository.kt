package app.lekker.client.recipes.domain

import app.lekker.client.domain.Fetched
import app.lekker.recipes.RecipeDetail
import app.lekker.recipes.RecipeInput
import app.lekker.recipes.RecipeSummary
import app.lekker.recipes.TagCount

/** The household's recipes. */
interface RecipeRepository {
    fun all(): Fetched<List<RecipeSummary>>

    fun one(id: Long): Fetched<RecipeDetail>

    fun tags(): Fetched<List<TagCount>>

    /** Saves a new recipe, or the one with this [id]. Its ingredients may be new to the library. */
    suspend fun save(id: Long?, input: RecipeInput): RecipeDetail

    suspend fun remove(id: Long)
}
