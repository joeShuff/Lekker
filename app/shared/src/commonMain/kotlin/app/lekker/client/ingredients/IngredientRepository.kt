package app.lekker.client.ingredients

import app.lekker.client.data.Cache
import app.lekker.client.data.Cached
import app.lekker.client.data.LekkerApi
import app.lekker.client.data.LiveUpdates
import app.lekker.ingredients.IngredientDto
import app.lekker.ingredients.IngredientInput
import app.lekker.ingredients.MergeRequest
import app.lekker.ingredients.ParseRequest
import app.lekker.ingredients.ParsedLineDto

private const val TOPIC = "ingredients"

/** The ingredient library part of the server's API. */
class IngredientRepository(private val cache: Cache, private val api: LekkerApi, private val live: LiveUpdates) {
    fun all(): Cached<List<IngredientDto>> = cache.of("/api/ingredients", TOPIC)

    /** Saves a new ingredient, or the one with this [id]. */
    suspend fun save(id: Long?, input: IngredientInput) {
        if (id == null) {
            api.post<Unit, IngredientInput>("/api/ingredients", input)
        } else {
            api.put<Unit, IngredientInput>("/api/ingredients/$id", input)
        }
        live.changed(TOPIC)
    }

    /** Uses [into] everywhere this one was, and removes it. */
    suspend fun merge(id: Long, into: Long) {
        api.post<Unit, MergeRequest>("/api/ingredients/$id/merge", MergeRequest(into))
        live.changed(TOPIC)
        live.changed("recipes")
    }

    suspend fun remove(id: Long) {
        api.delete("/api/ingredients/$id")
        live.changed(TOPIC)
    }

    /** Reads lines like "2 tbsp olive oil". */
    suspend fun parse(lines: List<String>): List<ParsedLineDto> = api.post("/api/parse-ingredients", ParseRequest(lines))
}
