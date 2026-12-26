package app.lekker.client.ingredients.domain

import app.lekker.client.domain.Fetched
import app.lekker.ingredients.CategoryDto

/** The aisles ingredients are found in. */
interface AisleRepository {
    fun all(): Fetched<List<CategoryDto>>

    /** Saves a new aisle, or renames the one with this [id]. */
    suspend fun save(id: Long?, name: String)

    /** Puts them in the order of these [ids]. */
    fun reorder(ids: List<Long>)

    suspend fun remove(id: Long)
}
