package app.lekker.client.recipes.domain

import app.lekker.client.domain.Fetched
import app.lekker.recipes.RecipeDetail
import app.lekker.recipes.RecipeInput
import app.lekker.recipes.RecipeShare
import app.lekker.recipes.RecipeShareInput
import app.lekker.recipes.RecipeSummary
import app.lekker.recipes.RecipeUses
import app.lekker.recipes.TagCount

/** The household's recipes. */
interface RecipeRepository {
    fun all(): Fetched<List<RecipeSummary>>

    fun one(id: Long): Fetched<RecipeDetail>

    fun tags(): Fetched<List<TagCount>>

    /** Which ingredients each recipe uses. */
    fun uses(): Fetched<List<RecipeUses>>

    /** Saves a new recipe, or the one with this [id]. Its ingredients may be new to the library. */
    suspend fun save(id: Long?, input: RecipeInput): RecipeDetail

    suspend fun remove(id: Long)

    /** A PDF of it, for so many [servings]. */
    suspend fun pdf(id: Long, servings: Int): ByteArray

    /** Its public link, without a token while it isn't shared. Refresh it after changing it. */
    fun share(id: Long): Fetched<RecipeShare>

    suspend fun startSharing(id: Long)

    suspend fun changeSharing(id: Long, change: RecipeShareInput)

    /** Ends the link for good. */
    suspend fun stopSharing(id: Long)
}
