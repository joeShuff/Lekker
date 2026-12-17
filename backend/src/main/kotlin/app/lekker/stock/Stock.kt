package app.lekker.stock

import org.jetbrains.exposed.v1.core.dao.id.LongIdTable
import org.jetbrains.exposed.v1.javatime.timestampWithTimeZone
import kotlinx.serialization.Serializable

object StorageLocations : LongIdTable("storage_locations") {
    val householdId = long("household_id")
    val name = text("name")
    val kind = text("kind")
    val position = integer("position")
}

object StockItems : LongIdTable("stock_items") {
    val householdId = long("household_id")
    val locationId = long("location_id")
    val name = text("name")
    val recipeId = long("recipe_id").nullable()
    val ingredientId = long("ingredient_id").nullable()
    val quantity = double("quantity")
    val unit = text("unit").nullable()
    val note = text("note").nullable()
    val addedAt = timestampWithTimeZone("added_at")
    val addedBy = long("added_by").nullable()
    val updatedAt = timestampWithTimeZone("updated_at")
}

object StockEvents : LongIdTable("stock_events") {
    val householdId = long("household_id")
    val stockItemId = long("stock_item_id").nullable()
    val name = text("name")
    val locationName = text("location_name")
    val kind = text("kind")
    val quantity = double("quantity")
    val unit = text("unit").nullable()
    val at = timestampWithTimeZone("at")
    val userId = long("user_id").nullable()
}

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
