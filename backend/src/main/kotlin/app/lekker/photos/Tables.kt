package app.lekker.photos

import org.jetbrains.exposed.v1.core.dao.id.LongIdTable
import org.jetbrains.exposed.v1.javatime.timestampWithTimeZone

object Photos : LongIdTable("photos") {
    val householdId = long("household_id")
    val fileName = text("file_name")
    val contentType = text("content_type")
    val width = integer("width").nullable()
    val height = integer("height").nullable()
    val uploadedBy = long("uploaded_by").nullable()
    val createdAt = timestampWithTimeZone("created_at")
}
