package app.lekker.imports

import org.jetbrains.exposed.v1.core.Table
import org.jetbrains.exposed.v1.core.dao.id.LongIdTable
import org.jetbrains.exposed.v1.javatime.timestampWithTimeZone

object ImportRuns : LongIdTable("import_runs") {
    val householdId = long("household_id")
    val provider = text("provider")
    val action = text("action")
    val status = text("status")
    val preview = bool("preview")
    val settings = text("settings")
    val progress = text("progress").nullable()
    val report = text("report").nullable()
    val error = text("error").nullable()
    val startedBy = long("started_by").nullable()
    val startedAt = timestampWithTimeZone("started_at")
    val finishedAt = timestampWithTimeZone("finished_at").nullable()
}

object ImportLinks : Table("import_links") {
    val householdId = long("household_id")
    val provider = text("provider")
    val kind = text("kind")
    val externalId = text("external_id")
    val lekkerId = long("lekker_id")
    override val primaryKey = PrimaryKey(householdId, provider, kind, externalId)
}
