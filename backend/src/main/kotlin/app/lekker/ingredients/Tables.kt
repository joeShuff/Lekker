package app.lekker.ingredients

import org.jetbrains.exposed.v1.core.dao.id.LongIdTable
import org.jetbrains.exposed.v1.javatime.timestampWithTimeZone

object Categories : LongIdTable("categories") {
    val householdId = long("household_id")
    val name = text("name")
    val position = integer("position")
}

object Ingredients : LongIdTable("ingredients") {
    val householdId = long("household_id")
    val name = text("name")
    val pluralName = text("plural_name").nullable()
    val categoryId = long("category_id").nullable()
    val defaultUnit = text("default_unit").nullable()
    val notes = text("notes").nullable()
    /** Kept in bulk, so recipes put it under "Check if needed" rather than straight on the list. */
    val bulkStored = bool("bulk_stored").default(false)
    val createdAt = timestampWithTimeZone("created_at")
}
