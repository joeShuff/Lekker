package app.lekker.plan

import org.jetbrains.exposed.v1.core.Table
import org.jetbrains.exposed.v1.core.dao.id.LongIdTable
import org.jetbrains.exposed.v1.javatime.date
import org.jetbrains.exposed.v1.javatime.timestampWithTimeZone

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

object MealPhotos : Table("meal_photos") {
    val mealId = long("meal_id")
    val photoId = long("photo_id")
    val position = integer("position")
    override val primaryKey = PrimaryKey(mealId, photoId)
}
