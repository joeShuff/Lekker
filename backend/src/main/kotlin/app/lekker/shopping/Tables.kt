package app.lekker.shopping

import app.lekker.json
import org.jetbrains.exposed.v1.core.Table
import org.jetbrains.exposed.v1.core.dao.id.LongIdTable
import org.jetbrains.exposed.v1.javatime.date
import org.jetbrains.exposed.v1.javatime.timestampWithTimeZone
import org.jetbrains.exposed.v1.json.jsonb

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
    /** A recipe wants this bulk stored ingredient, but nobody has looked yet whether there's enough at home. */
    val checkIfNeeded = bool("check_if_needed").default(false)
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

/** What happened to an item, one row per change. Kept for good, even once the item is gone. */
object ShoppingItemEvents : LongIdTable("shopping_item_events") {
    val householdId = long("household_id")
    val itemId = long("item_id")
    val name = text("name")
    val ingredientId = long("ingredient_id").nullable()
    val kind = text("kind")
    val userId = long("user_id").nullable()
    val at = timestampWithTimeZone("at")
    val details = jsonb<ItemEventDetails>("details", json)
}

object ShopCheckoffs : LongIdTable("shop_checkoffs") {
    val householdId = long("household_id")
    val shopId = long("shop_id")
    val itemKey = text("item_key")
    val categoryId = long("category_id").nullable()
    val checkedAt = timestampWithTimeZone("checked_at")
}

/** What was bought: one row per tick, kept after the item is cleared from its list. */
object Purchases : LongIdTable("purchases") {
    val householdId = long("household_id")
    val itemId = long("item_id").nullable()
    val name = text("name")
    val ingredientId = long("ingredient_id").nullable()
    val amount = double("amount").nullable()
    val unit = text("unit").nullable()
    val note = text("note").nullable()
    val shopId = long("shop_id").nullable()
    val boughtBy = long("bought_by").nullable()
    val boughtAt = timestampWithTimeZone("bought_at")
    /** When someone said it was used up. */
    val usedAt = timestampWithTimeZone("used_at").nullable()
    val snoozedUntil = date("snoozed_until").nullable()
}

object ItemMemory : Table("item_memory") {
    val householdId = long("household_id")
    val nameKey = text("name_key")
    val name = text("name")
    val categoryId = long("category_id").nullable()
    val uses = integer("uses")
    val lastUsed = timestampWithTimeZone("last_used")
    /** Goes up by 1 each time the item is bought and halves every [SCORE_HALF_LIFE_DAYS] days, as of [lastUsed]. */
    val score = double("score")
    override val primaryKey = PrimaryKey(householdId, nameKey)
}

/** A note and tags an item has been added with, offered as its own suggestion. */
object ItemMemoryVariants : LongIdTable("item_memory_variants") {
    val householdId = long("household_id")
    val nameKey = text("name_key")
    val note = text("note").nullable()
    val tags = array<String>("tags")
    val lastUsed = timestampWithTimeZone("last_used")
}
