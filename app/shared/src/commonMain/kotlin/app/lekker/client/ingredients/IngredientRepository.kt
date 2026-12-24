package app.lekker.client.ingredients

import app.lekker.client.data.Cache
import app.lekker.client.data.Cached
import app.lekker.ingredients.IngredientDto

/** The ingredient library part of the server's API. */
class IngredientRepository(private val cache: Cache) {
    fun all(): Cached<List<IngredientDto>> = cache.of("/api/ingredients", "ingredients")
}
