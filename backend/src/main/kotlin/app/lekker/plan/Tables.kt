package app.lekker.plan

import app.lekker.json
import org.jetbrains.exposed.v1.core.Table
import org.jetbrains.exposed.v1.core.dao.id.LongIdTable
import org.jetbrains.exposed.v1.javatime.date
import org.jetbrains.exposed.v1.javatime.timestampWithTimeZone
import org.jetbrains.exposed.v1.json.jsonb

object MealPlan : LongIdTable("meal_plan") {
    val householdId = long("household_id")
    val date = date("date")
    val slot = text("slot")
    val title = text("title")
    val recipeId = long("recipe_id").nullable()
    val stockItemId = long("stock_item_id").nullable()
    val servings = integer("servings").nullable()
    val note = text("note").nullable()
    val done = bool("done")
    val comment = text("comment").nullable()
    val leftovers = double("leftovers").nullable()
    val leftoversUnit = text("leftovers_unit").nullable()
    val createdBy = long("created_by").nullable()
    val createdAt = timestampWithTimeZone("created_at")
}

/** What happened to a meal, one row per change. Kept for good, even once the meal is gone. */
object MealEvents : LongIdTable("meal_events") {
    val householdId = long("household_id")
    val mealId = long("meal_id")
    val title = text("title")
    val recipeId = long("recipe_id").nullable()
    val kind = text("kind")
    val userId = long("user_id").nullable()
    val at = timestampWithTimeZone("at")
    val swapEventId = long("swap_event_id").nullable()
    val details = jsonb<MealEventDetails>("details", json)
}

object MealPhotos : Table("meal_photos") {
    val mealId = long("meal_id")
    val photoId = long("photo_id")
    val position = integer("position")
    override val primaryKey = PrimaryKey(mealId, photoId)
}
