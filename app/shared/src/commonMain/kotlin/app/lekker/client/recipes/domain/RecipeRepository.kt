package app.lekker.client.recipes.domain

import app.lekker.client.domain.Fetched
import app.lekker.recipes.RecipeSummary

/** The household's recipes. */
interface RecipeRepository {
    fun all(): Fetched<List<RecipeSummary>>
}
