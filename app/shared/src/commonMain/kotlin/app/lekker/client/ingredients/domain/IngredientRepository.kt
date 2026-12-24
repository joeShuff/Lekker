package app.lekker.client.ingredients.domain

import app.lekker.client.domain.Fetched
import app.lekker.ingredients.IngredientDto
import app.lekker.ingredients.IngredientInput
import app.lekker.ingredients.ParsedLineDto

/** The ingredient library. */
interface IngredientRepository {
    fun all(): Fetched<List<IngredientDto>>

    /** Saves a new ingredient, or the one with this [id]. */
    suspend fun save(id: Long?, input: IngredientInput)

    /** Uses [into] everywhere this one was, and removes it. */
    suspend fun merge(id: Long, into: Long)

    suspend fun remove(id: Long)

    /** Reads lines like "2 tbsp olive oil". */
    suspend fun parse(lines: List<String>): List<ParsedLineDto>
}
