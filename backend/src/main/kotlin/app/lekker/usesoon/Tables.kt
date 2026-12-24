package app.lekker.usesoon

import org.jetbrains.exposed.v1.core.Table

/** What the household has said about how long something keeps, over the built-in guess. */
object KeepTimes : Table("keep_times") {
    val householdId = long("household_id")
    val nameKey = text("name_key")
    val name = text("name")
    /** NULL means go by the built-in guess. */
    val days = integer("days").nullable()
    /** Never show it under "Use soon". */
    val hidden = bool("hidden")
    override val primaryKey = PrimaryKey(householdId, nameKey)
}
