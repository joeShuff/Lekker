package app.lekker.sync

import org.jetbrains.exposed.v1.core.Table
import org.jetbrains.exposed.v1.javatime.timestampWithTimeZone

object AppliedChanges : Table("applied_changes") {
    val userId = long("user_id")
    val changeId = text("change_id")
    val startedAt = timestampWithTimeZone("started_at")
    val status = integer("status").nullable()
    val body = text("body").nullable()
    override val primaryKey = PrimaryKey(userId, changeId)
}
