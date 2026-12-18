package app.lekker.plan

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
    val createdBy = long("created_by").nullable()
    val createdAt = timestampWithTimeZone("created_at")
}
