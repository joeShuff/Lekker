package app.lekker.household

import app.lekker.auth.Tokens
import app.lekker.core.MAX_NAME
import app.lekker.core.badRequest
import app.lekker.core.checkLength
import app.lekker.core.forbidden
import app.lekker.core.iso
import app.lekker.core.notFound
import app.lekker.core.now
import app.lekker.core.realNow
import app.lekker.core.seedHousehold
import app.lekker.history.HouseholdEventKind
import app.lekker.history.recordHousehold
import app.lekker.shopping.ItemChange
import org.jetbrains.exposed.v1.core.JoinType
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.greater
import org.jetbrains.exposed.v1.core.inList
import org.jetbrains.exposed.v1.core.or
import org.jetbrains.exposed.v1.jdbc.JdbcTransaction
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.insertAndGetId
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update

/** Creates a household owned by [userId] and makes it their current one. Returns its id. */
fun JdbcTransaction.createHousehold(userId: Long, name: String): Long {
    if (name.isBlank()) badRequest("Give the household a name")
    checkLength(name, MAX_NAME, "The name")
    val id = Households.insertAndGetId {
        it[Households.name] = name.trim()
        it[unitSystem] = "metric"
        it[createdAt] = now()
    }.value
    HouseholdMembers.insert {
        it[householdId] = id
        it[HouseholdMembers.userId] = userId
        it[role] = "owner"
        it[joinedAt] = now()
    }
    Users.update({ Users.id eq userId }) { it[currentHouseholdId] = id }
    seedHousehold(id)
    return id
}

fun JdbcTransaction.switchHousehold(userId: Long, householdId: Long) {
    if (!lockMembership(householdId, userId)) forbidden("You're not in that household")
    Users.update({ Users.id eq userId }) { it[currentHouseholdId] = householdId }
}

/**
 * Whether [userId] is in the household. Holds on to their membership until the transaction ends, so being taken out at
 * the same moment waits, and then clears the household this one is about to set.
 */
private fun JdbcTransaction.lockMembership(householdId: Long, userId: Long): Boolean = HouseholdMembers.selectAll()
    .where { (HouseholdMembers.householdId eq householdId) and (HouseholdMembers.userId eq userId) }.forUpdate().singleOrNull() != null

fun JdbcTransaction.isMember(householdId: Long, userId: Long): Boolean = HouseholdMembers.selectAll()
    .where { (HouseholdMembers.householdId eq householdId) and (HouseholdMembers.userId eq userId) }.any()

/** The household a code lets people into, or a 400 when it's unknown, used or too old by the server's own clock. */
fun JdbcTransaction.findInvite(code: String): Long {
    // Locked, so two people using it at the same moment take turns, and the second finds it used.
    val invite = HouseholdInvites.selectAll()
        .where { (HouseholdInvites.code eq code.trim()) and (HouseholdInvites.expiresAt greater realNow()) }
        .forUpdate().singleOrNull()
    val used = invite != null && invite[HouseholdInvites.singleUse] &&
        HouseholdInviteUses.selectAll().where { HouseholdInviteUses.code eq invite[HouseholdInvites.code] }.any()
    if (invite == null || used) badRequest("That invite code is invalid, has expired or was already used")
    return invite[HouseholdInvites.householdId]
}

/** Adds the user to the household behind a valid invite code, and records that they used it. Returns the household id. */
fun JdbcTransaction.redeemInvite(code: String, userId: Long): Long {
    val householdId = findInvite(code)
    if (!lockMembership(householdId, userId)) {
        HouseholdMembers.insert {
            it[HouseholdMembers.householdId] = householdId
            it[HouseholdMembers.userId] = userId
            it[role] = "member"
            it[joinedAt] = now()
        }
        HouseholdInviteUses.insert {
            it[HouseholdInviteUses.code] = code.trim()
            it[HouseholdInviteUses.userId] = userId
            it[usedAt] = realNow()
        }
        recordHousehold(householdId, userId, HouseholdEventKind.MEMBER_JOINED, displayName(userId))
    }
    Users.update({ Users.id eq userId }) { it[currentHouseholdId] = householdId }
    return householdId
}

fun JdbcTransaction.displayName(userId: Long): String =
    Users.selectAll().where { Users.id eq userId }.single()[Users.displayName]

fun JdbcTransaction.householdDetail(householdId: Long): HouseholdDetail {
    val h = Households.selectAll().where { Households.id eq householdId }.singleOrNull() ?: notFound()
    val members = HouseholdMembers.join(Users, JoinType.INNER, HouseholdMembers.userId, Users.id)
        .selectAll().where { HouseholdMembers.householdId eq householdId }
        .orderBy(HouseholdMembers.joinedAt to SortOrder.ASC)
        .map { Member(it[Users.id].value, it[Users.displayName], it[Users.email], it[HouseholdMembers.role]) }
    return HouseholdDetail(householdId, h[Households.name], h[Households.unitSystem], members, h.features(), h[Households.ovenScale])
}

/** Which features are on, from a row of [Households]. */
fun ResultRow.features() = HouseholdFeatures(this[Households.planEnabled], this[Households.shoppingEnabled], this[Households.freezerEnabled])

fun JdbcTransaction.updateHousehold(householdId: Long, req: UpdateHouseholdRequest) {
    if (req.unitSystem != null && req.unitSystem !in UNIT_SYSTEMS) badRequest("Unknown unit system")
    if (req.ovenScale != null && req.ovenScale !in OVEN_SCALES) badRequest("Unknown oven scale")
    if (req.name != null && req.name.isBlank()) badRequest("Give the household a name")
    checkLength(req.name, MAX_NAME, "The name")
    val features = req.features
    val changes = listOf(req.name, req.unitSystem, req.ovenScale, features?.plan, features?.shopping, features?.freezer)
    if (changes.all { it == null }) return
    Households.update({ Households.id eq householdId }) {
        req.name?.let { n -> it[name] = n.trim() }
        req.unitSystem?.let { u -> it[unitSystem] = u }
        req.ovenScale?.let { s -> it[ovenScale] = s }
        features?.plan?.let { on -> it[planEnabled] = on }
        features?.shopping?.let { on -> it[shoppingEnabled] = on }
        features?.freezer?.let { on -> it[freezerEnabled] = on }
    }
}

/** What's different about a household's settings after an edit. */
fun settingChanges(before: HouseholdDetail, after: HouseholdDetail): List<ItemChange> = listOf(
    ItemChange("name", before.name, after.name),
    ItemChange("units", before.unitSystem, after.unitSystem),
    ItemChange("ovenScale", before.ovenScale, after.ovenScale),
    ItemChange("plan", before.features.plan.toString(), after.features.plan.toString()),
    ItemChange("shopping", before.features.shopping.toString(), after.features.shopping.toString()),
    ItemChange("freezer", before.features.freezer.toString(), after.features.freezer.toString()),
).filter { it.from != it.to }

/** A code that lets one person join the household within a week, or any number of people if it isn't [singleUse]. */
fun JdbcTransaction.createInvite(householdId: Long, userId: Long, singleUse: Boolean): Invite {
    val code = Tokens.newToken(6).replace('-', 'x').replace('_', 'y').uppercase()
    val expires = realNow().plusDays(7)
    HouseholdInvites.insert {
        it[HouseholdInvites.code] = code
        it[HouseholdInvites.householdId] = householdId
        it[createdBy] = userId
        it[createdAt] = now()
        it[expiresAt] = expires
        it[HouseholdInvites.singleUse] = singleUse
    }
    return Invite(code, expires.iso(), singleUse)
}

/**
 * Takes someone out of the household. Anyone can leave; only the owner can remove others. Ends the invites that could
 * bring them back: ones they made, and ones they joined with. Returns whether they were in it.
 */
fun JdbcTransaction.removeMember(householdId: Long, byUserId: Long, target: Long): Boolean {
    val myRole = HouseholdMembers.selectAll()
        .where { (HouseholdMembers.householdId eq householdId) and (HouseholdMembers.userId eq byUserId) }
        .single()[HouseholdMembers.role]
    if (target != byUserId && myRole != "owner") forbidden("Only the household owner can remove people")
    val removed = HouseholdMembers.deleteWhere { (HouseholdMembers.householdId eq householdId) and (HouseholdMembers.userId eq target) }
    val joinedWith = HouseholdInviteUses.selectAll().where { HouseholdInviteUses.userId eq target }.map { it[HouseholdInviteUses.code] }
    val now = realNow()
    HouseholdInvites.update({
        (HouseholdInvites.householdId eq householdId) and (HouseholdInvites.expiresAt greater now) and
            ((HouseholdInvites.createdBy eq target) or (HouseholdInvites.code inList joinedWith))
    }) { it[expiresAt] = now }
    Users.update({ (Users.id eq target) and (Users.currentHouseholdId eq householdId) }) { it[currentHouseholdId] = null }
    return removed > 0
}
