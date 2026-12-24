package app.lekker.client.recipes.data

import app.lekker.client.data.Cache
import app.lekker.client.data.Cached
import app.lekker.client.data.LekkerApi
import app.lekker.client.data.LiveUpdates
import app.lekker.client.recipes.domain.RecipeRepository
import app.lekker.recipes.RecipeDetail
import app.lekker.recipes.RecipeInput
import app.lekker.recipes.RecipeShare
import app.lekker.recipes.RecipeShareInput
import app.lekker.recipes.RecipeSummary
import app.lekker.recipes.RecipeUses
import app.lekker.recipes.TagCount

private const val TOPIC = "recipes"

/** The recipe part of the server's API. */
class RecipeRepositoryImpl(private val cache: Cache, private val api: LekkerApi, private val live: LiveUpdates) : RecipeRepository {
    override fun all(): Cached<List<RecipeSummary>> = cache.of("/api/recipes", TOPIC)

    override fun one(id: Long): Cached<RecipeDetail> = cache.of("/api/recipes/$id", TOPIC)

    override fun tags(): Cached<List<TagCount>> = cache.of("/api/recipe-tags", TOPIC)

    override fun uses(): Cached<List<RecipeUses>> = cache.of("/api/recipe-ingredients", TOPIC)

    override suspend fun save(id: Long?, input: RecipeInput): RecipeDetail {
        val saved: RecipeDetail = if (id == null) api.post("/api/recipes", input) else api.put("/api/recipes/$id", input)
        live.changed(TOPIC)
        live.changed("ingredients")
        return saved
    }

    override suspend fun remove(id: Long) {
        api.delete("/api/recipes/$id")
        live.changed(TOPIC)
    }

    override suspend fun pdf(id: Long, servings: Int): ByteArray = api.download("/api/recipes/$id/pdf?servings=$servings")

    override fun share(id: Long): Cached<RecipeShare> = cache.of("/api/recipes/$id/share", TOPIC)

    override suspend fun startSharing(id: Long) {
        api.post<RecipeShare, Map<String, String>>("/api/recipes/$id/share", emptyMap())
    }

    override suspend fun changeSharing(id: Long, change: RecipeShareInput) {
        api.patch<RecipeShare, RecipeShareInput>("/api/recipes/$id/share", change)
    }

    override suspend fun stopSharing(id: Long) {
        api.delete("/api/recipes/$id/share")
    }
}
