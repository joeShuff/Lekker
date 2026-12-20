package app.lekker.stock

import kotlinx.serialization.Serializable

val LOCATION_KINDS = setOf("freezer", "fridge", "cupboard", "other")

@Serializable
data class LocationDto(val id: Long, val name: String, val kind: String, val itemCount: Int = 0, val portions: Double = 0.0)

@Serializable
data class LocationInput(val name: String, val kind: String = "other")

@Serializable
data class StockItemDto(
    val id: Long,
    val locationId: Long,
    val locationName: String,
    val locationKind: String,
    val name: String,
    val recipeId: Long? = null,
    val recipeCoverPhotoId: Long? = null,
    val ingredientId: Long? = null,
    /** Portions, or an amount in [unit]. */
    val quantity: Double,
    val unit: String? = null,
    val note: String? = null,
    val addedAt: String,
    val addedBy: String? = null,
)

@Serializable
data class StockInput(
    val locationId: Long,
    val name: String? = null,
    val recipeId: Long? = null,
    val ingredientId: Long? = null,
    val quantity: Double = 1.0,
    val unit: String? = null,
    val note: String? = null,
    /** ISO date or date-time. Defaults to now. */
    val addedAt: String? = null,
    /** The planned meal these are leftovers of, so its history shows them. */
    val mealId: Long? = null,
)

@Serializable
data class StockPatch(
    val name: String? = null,
    val locationId: Long? = null,
    val quantity: Double? = null,
    val note: String? = null,
    val addedAt: String? = null,
)

@Serializable
data class UseRequest(val quantity: Double = 1.0)

@Serializable
data class StockEventDto(
    val id: Long,
    val stockItemId: Long? = null,
    val name: String,
    val locationName: String,
    val kind: String,
    val quantity: Double,
    val unit: String? = null,
    val at: String,
    val by: String? = null,
)
