package app.lekker.client.ingredients.domain

import app.lekker.client.domain.Fetched
import app.lekker.ingredients.IngredientDto

/** The ingredient library. */
interface IngredientRepository {
    fun all(): Fetched<List<IngredientDto>>
}
