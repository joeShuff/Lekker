package app.lekker.stock

import org.jetbrains.exposed.v1.core.dao.id.LongIdTable
import org.jetbrains.exposed.v1.javatime.date
import org.jetbrains.exposed.v1.javatime.timestampWithTimeZone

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
    /** "Use soon" says nothing about it until this day. */
    val snoozedUntil = date("snoozed_until").nullable()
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
