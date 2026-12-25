package app.lekker.cards

import org.jetbrains.exposed.v1.core.dao.id.LongIdTable
import org.jetbrains.exposed.v1.javatime.timestampWithTimeZone

object LoyaltyCards : LongIdTable("loyalty_cards") {
    val householdId = long("household_id")
    val name = text("name")
    val number = text("number")
    val format = text("format").nullable()
    val colour = text("colour")
    val shopId = long("shop_id").nullable()
    val note = text("note").nullable()
    val createdAt = timestampWithTimeZone("created_at")
}
