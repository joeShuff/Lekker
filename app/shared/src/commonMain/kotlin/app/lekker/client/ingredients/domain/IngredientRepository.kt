package app.lekker.client.ingredients.domain

import app.lekker.client.domain.Fetched
import app.lekker.ingredients.IngredientDto
import app.lekker.ingredients.ParsedLineDto

/** The ingredient library. */
interface IngredientRepository {
    fun all(): Fetched<List<IngredientDto>>

    /** Reads lines like "2 tbsp olive oil". */
    suspend fun parse(lines: List<String>): List<ParsedLineDto>
}
