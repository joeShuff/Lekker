package app.lekker.household

import org.jetbrains.exposed.v1.core.Table
import org.jetbrains.exposed.v1.core.dao.id.LongIdTable
import org.jetbrains.exposed.v1.javatime.timestampWithTimeZone

object Users : LongIdTable("users") {
    val email = text("email")
    val displayName = text("display_name")
    val passwordHash = text("password_hash")
    val currentHouseholdId = long("current_household_id").nullable()
    val createdAt = timestampWithTimeZone("created_at")
}

object Sessions : Table("sessions") {
    val tokenHash = text("token_hash")
    val userId = long("user_id")
    val createdAt = timestampWithTimeZone("created_at")
    val expiresAt = timestampWithTimeZone("expires_at")
    override val primaryKey = PrimaryKey(tokenHash)
}

object Households : LongIdTable("households") {
    val name = text("name")
    val unitSystem = text("unit_system")
    val ovenScale = text("oven_scale").default("celsius")
    val planEnabled = bool("plan_enabled").default(true)
    val shoppingEnabled = bool("shopping_enabled").default(true)
    val freezerEnabled = bool("freezer_enabled").default(true)
    val backupEvery = text("backup_every").default("daily")
    val backupKeep = integer("backup_keep").default(7)
    val backupFailedAt = timestampWithTimeZone("backup_failed_at").nullable()
    val createdAt = timestampWithTimeZone("created_at")
}

object HouseholdMembers : Table("household_members") {
    val householdId = long("household_id")
    val userId = long("user_id")
    val role = text("role")
    val joinedAt = timestampWithTimeZone("joined_at")
    override val primaryKey = PrimaryKey(householdId, userId)
}

object HouseholdInvites : Table("household_invites") {
    val code = text("code")
    val householdId = long("household_id")
    val createdBy = long("created_by")
    val createdAt = timestampWithTimeZone("created_at")
    val expiresAt = timestampWithTimeZone("expires_at")
    val singleUse = bool("single_use").default(true)
    override val primaryKey = PrimaryKey(code)
}

/** Who joined with which invite. */
object HouseholdInviteUses : LongIdTable("household_invite_uses") {
    val code = text("code")
    val userId = long("user_id").nullable()
    val usedAt = timestampWithTimeZone("used_at")
}
