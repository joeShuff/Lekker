package app.lekker.menus

import org.jetbrains.exposed.v1.core.Table
import org.jetbrains.exposed.v1.core.dao.id.LongIdTable
import org.jetbrains.exposed.v1.javatime.timestampWithTimeZone

object Menus : LongIdTable("menus") {
    val householdId = long("household_id")
    val name = text("name")
    val people = integer("people")
    val createdBy = long("created_by").nullable()
    val createdAt = timestampWithTimeZone("created_at")
}

object MenuDishes : Table("menu_dishes") {
    val menuId = long("menu_id")
    val recipeId = long("recipe_id")
    val servings = integer("servings")
    val position = integer("position")
    override val primaryKey = PrimaryKey(menuId, recipeId)
}
