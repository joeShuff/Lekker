package app.lekker.client.ingredients.data

import app.lekker.client.data.Cache
import app.lekker.client.data.Cached
import app.lekker.client.data.LekkerApi
import app.lekker.client.ingredients.domain.IngredientRepository
import app.lekker.ingredients.IngredientDto
import app.lekker.ingredients.ParseRequest
import app.lekker.ingredients.ParsedLineDto

/** The ingredient library part of the server's API. */
class IngredientRepositoryImpl(private val cache: Cache, private val api: LekkerApi) : IngredientRepository {
    override fun all(): Cached<List<IngredientDto>> = cache.of("/api/ingredients", "ingredients")

    override suspend fun parse(lines: List<String>): List<ParsedLineDto> = api.post("/api/parse-ingredients", ParseRequest(lines))
}
