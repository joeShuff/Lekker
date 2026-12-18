package app.lekker.shopping

import org.jetbrains.exposed.v1.core.Table
import org.jetbrains.exposed.v1.core.dao.id.LongIdTable
import org.jetbrains.exposed.v1.javatime.timestampWithTimeZone

object Shops : LongIdTable("shops") {
    val householdId = long("household_id")
    val name = text("name")
    val createdAt = timestampWithTimeZone("created_at")
}

object ShoppingLists : LongIdTable("shopping_lists") {
    val householdId = long("household_id")
    val name = text("name")
    val shopId = long("shop_id").nullable()
    val position = integer("position")
    val createdAt = timestampWithTimeZone("created_at")
}

object ShoppingItems : LongIdTable("shopping_items") {
    val listId = long("list_id")
    val householdId = long("household_id")
    val name = text("name")
    val ingredientId = long("ingredient_id").nullable()
    val amount = double("amount").nullable()
    val unit = text("unit").nullable()
    val note = text("note").nullable()
    val priority = text("priority")
    val categoryId = long("category_id").nullable()
    val recipeId = long("recipe_id").nullable()
    val addedBy = long("added_by").nullable()
    val createdAt = timestampWithTimeZone("created_at")
    val updatedAt = timestampWithTimeZone("updated_at")
    val checkedAt = timestampWithTimeZone("checked_at").nullable()
    val checkedBy = long("checked_by").nullable()
}

object ShoppingItemTags : Table("shopping_item_tags") {
    val itemId = long("item_id")
    val tag = text("tag")
    override val primaryKey = PrimaryKey(itemId, tag)
}

object ShopCheckoffs : LongIdTable("shop_checkoffs") {
    val householdId = long("household_id")
    val shopId = long("shop_id")
    val itemKey = text("item_key")
    val categoryId = long("category_id").nullable()
    val checkedAt = timestampWithTimeZone("checked_at")
}

object ItemMemory : Table("item_memory") {
    val householdId = long("household_id")
    val nameKey = text("name_key")
    val name = text("name")
    val categoryId = long("category_id").nullable()
    val uses = integer("uses")
    val lastUsed = timestampWithTimeZone("last_used")
    override val primaryKey = PrimaryKey(householdId, nameKey)
}
