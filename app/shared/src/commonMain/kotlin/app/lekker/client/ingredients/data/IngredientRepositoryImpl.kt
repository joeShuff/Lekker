package app.lekker.client.ingredients.data

import app.lekker.client.data.Cache
import app.lekker.client.data.Cached
import app.lekker.client.ingredients.domain.IngredientRepository
import app.lekker.ingredients.IngredientDto

/** The ingredient library part of the server's API. */
class IngredientRepositoryImpl(private val cache: Cache) : IngredientRepository {
    override fun all(): Cached<List<IngredientDto>> = cache.of("/api/ingredients", "ingredients")
}
