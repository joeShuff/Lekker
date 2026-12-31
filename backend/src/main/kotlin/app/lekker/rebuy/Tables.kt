package app.lekker.rebuy

import org.jetbrains.exposed.v1.core.Table
import org.jetbrains.exposed.v1.javatime.date

/** What the household has said about suggestions to buy something again. */
object RebuyChoices : Table("rebuy_choices") {
    val householdId = long("household_id")
    val nameKey = text("name_key")
    val name = text("name")
    val snoozedUntil = date("snoozed_until").nullable()
    /** Never suggest it. */
    val hidden = bool("hidden")
    override val primaryKey = PrimaryKey(householdId, nameKey)
}
