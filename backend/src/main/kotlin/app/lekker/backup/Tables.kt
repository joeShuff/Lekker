package app.lekker.backup

import org.jetbrains.exposed.v1.core.dao.id.LongIdTable
import org.jetbrains.exposed.v1.javatime.timestampWithTimeZone

/** The backups there are files for. When and how many are settings on the household. */
object HouseholdBackups : LongIdTable("household_backups") {
    val householdId = long("household_id")
    val fileName = text("file_name")
    val sizeBytes = long("size_bytes")
    val automatic = bool("automatic")
    val madeBy = long("made_by").nullable()
    val madeAt = timestampWithTimeZone("made_at")
    val recipes = integer("recipes")
    val meals = integer("meals")
    val photos = integer("photos")
}
