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
import org.jetbrains.exposed.v1.core.JoinType
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.greater
import org.jetbrains.exposed.v1.core.lessEq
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

/** The household a code lets people into, or a 400 when it's unknown or too old by the server's own clock. */
fun JdbcTransaction.findInvite(code: String): Long = HouseholdInvites.selectAll()
    .where { (HouseholdInvites.code eq code.trim()) and (HouseholdInvites.expiresAt greater realNow()) }
    .singleOrNull()?.get(HouseholdInvites.householdId) ?: badRequest("That invite code is invalid or has expired")

/** Adds the user to the household behind a valid invite code. Returns the household id. */
fun JdbcTransaction.redeemInvite(code: String, userId: Long): Long {
    val householdId = findInvite(code)
    if (!lockMembership(householdId, userId)) {
        HouseholdMembers.insert {
            it[HouseholdMembers.householdId] = householdId
            it[HouseholdMembers.userId] = userId
            it[role] = "member"
            it[joinedAt] = realNow()
        }
    }
    Users.update({ Users.id eq userId }) { it[currentHouseholdId] = householdId }
    return householdId
}

fun JdbcTransaction.householdDetail(householdId: Long): HouseholdDetail {
    val h = Households.selectAll().where { Households.id eq householdId }.singleOrNull() ?: notFound()
    val members = HouseholdMembers.join(Users, JoinType.INNER, HouseholdMembers.userId, Users.id)
        .selectAll().where { HouseholdMembers.householdId eq householdId }
        .orderBy(HouseholdMembers.joinedAt to SortOrder.ASC)
        .map { Member(it[Users.id].value, it[Users.displayName], it[Users.email], it[HouseholdMembers.role]) }
    return HouseholdDetail(householdId, h[Households.name], h[Households.unitSystem], members, h.features())
}

/** Which features are on, from a row of [Households]. */
fun ResultRow.features() = HouseholdFeatures(this[Households.planEnabled], this[Households.shoppingEnabled], this[Households.freezerEnabled])

fun JdbcTransaction.updateHousehold(householdId: Long, req: UpdateHouseholdRequest) {
    if (req.unitSystem != null && req.unitSystem !in UNIT_SYSTEMS) badRequest("Unknown unit system")
    if (req.name != null && req.name.isBlank()) badRequest("Give the household a name")
    checkLength(req.name, MAX_NAME, "The name")
    val features = req.features
    if (req.name == null && req.unitSystem == null && features?.plan == null && features?.shopping == null && features?.freezer == null) return
    Households.update({ Households.id eq householdId }) {
        req.name?.let { n -> it[name] = n.trim() }
        req.unitSystem?.let { u -> it[unitSystem] = u }
        features?.plan?.let { on -> it[planEnabled] = on }
        features?.shopping?.let { on -> it[shoppingEnabled] = on }
        features?.freezer?.let { on -> it[freezerEnabled] = on }
    }
}

/** A week-long code that lets someone join the household. */
fun JdbcTransaction.createInvite(householdId: Long, userId: Long): Invite {
    val code = Tokens.newToken(6).replace('-', 'x').replace('_', 'y').uppercase()
    val created = realNow()
    val expires = created.plusDays(7)
    HouseholdInvites.insert {
        it[HouseholdInvites.code] = code
        it[HouseholdInvites.householdId] = householdId
        it[createdBy] = userId
        it[createdAt] = created
        it[expiresAt] = expires
    }
    return Invite(code, expires.iso())
}

/**
 * Takes someone out of the household. Anyone can leave; only the owner can remove others. Ends the invites that could
 * bring them back: ones they made, and ones from before they joined, as they may have joined with one of those.
 */
fun JdbcTransaction.removeMember(householdId: Long, byUserId: Long, target: Long) {
    val myRole = HouseholdMembers.selectAll()
        .where { (HouseholdMembers.householdId eq householdId) and (HouseholdMembers.userId eq byUserId) }
        .single()[HouseholdMembers.role]
    if (target != byUserId && myRole != "owner") forbidden("Only the household owner can remove people")
    val membership = (HouseholdMembers.householdId eq householdId) and (HouseholdMembers.userId eq target)
    HouseholdMembers.selectAll().where { membership }.singleOrNull()?.let { member ->
        val joined = member[HouseholdMembers.joinedAt]
        HouseholdInvites.deleteWhere {
            (HouseholdInvites.householdId eq householdId) and ((createdBy eq target) or (createdAt lessEq joined))
        }
    }
    HouseholdMembers.deleteWhere { membership }
    Users.update({ (Users.id eq target) and (Users.currentHouseholdId eq householdId) }) { it[currentHouseholdId] = null }
}
