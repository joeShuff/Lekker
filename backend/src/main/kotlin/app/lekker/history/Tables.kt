package app.lekker.history

import app.lekker.json
import org.jetbrains.exposed.v1.core.dao.id.LongIdTable
import org.jetbrains.exposed.v1.javatime.timestampWithTimeZone
import org.jetbrains.exposed.v1.json.jsonb

/** What happened in a household outside the plan, the lists' items and the freezer, which keep their own events. Kept for good. */
object HouseholdEvents : LongIdTable("household_events") {
    val householdId = long("household_id")
    val kind = text("kind")
    val name = text("name")
    val userId = long("user_id").nullable()
    val at = timestampWithTimeZone("at")
    val details = jsonb<HouseholdEventDetails>("details", json)
}
