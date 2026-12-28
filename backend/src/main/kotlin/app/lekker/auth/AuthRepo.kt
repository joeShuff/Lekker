package app.lekker.auth

import app.lekker.core.MAX_NAME
import app.lekker.core.badRequest
import app.lekker.core.checkLength
import app.lekker.core.conflict
import app.lekker.core.forbidden
import app.lekker.core.now
import app.lekker.core.realNow
import app.lekker.household.HouseholdMembers
import app.lekker.household.Households
import app.lekker.household.Sessions
import app.lekker.household.Users
import app.lekker.household.features
import app.lekker.household.findInvite
import app.lekker.household.redeemInvite
import org.jetbrains.exposed.v1.core.JoinType
import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.greater
import org.jetbrains.exposed.v1.core.lowerCase
import org.jetbrains.exposed.v1.jdbc.JdbcTransaction
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.insertAndGetId
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update

fun JdbcTransaction.loadMe(userId: Long): MeResponse {
    val u = Users.selectAll().where { Users.id eq userId }.single()
    val households = HouseholdMembers.join(Households, JoinType.INNER, HouseholdMembers.householdId, Households.id)
        .selectAll().where { HouseholdMembers.userId eq userId }
        .orderBy(Households.name to SortOrder.ASC)
        .map { HouseholdSummary(it[Households.id].value, it[Households.name], it[HouseholdMembers.role], it[Households.unitSystem], it.features(), it[Households.ovenScale]) }
    return MeResponse(u[Users.id].value, u[Users.email], u[Users.displayName], u[Users.currentHouseholdId], households)
}

/** The user behind a session token's hash, or null when it is unknown or expired. */
fun JdbcTransaction.sessionUser(tokenHash: String): AuthUser? {
    val userId = Sessions.selectAll()
        .where { (Sessions.tokenHash eq tokenHash) and (Sessions.expiresAt greater realNow()) }
        .singleOrNull()?.get(Sessions.userId) ?: return null
    return Users.selectAll().where { Users.id eq userId }.singleOrNull()?.let {
        AuthUser(it[Users.id].value, it[Users.email], it[Users.displayName], it[Users.currentHouseholdId])
    }
}

/** Anyone may sign up while there are no users yet, or when open registration is on. */
fun JdbcTransaction.registrationOpen(openRegistration: Boolean): Boolean = openRegistration || Users.selectAll().empty()

/** A 400 for a password an account can't have. */
fun checkNewPassword(password: String) {
    if (password.length < 8) badRequest("Password must be at least 8 characters")
    if (!Passwords.fits(password)) badRequest("That password is too long")
}

/** Something on each side of an @, and no spaces. Only sending to it could tell more. */
private val EMAIL = Regex("[^\\s@]+@[^\\s@]+")

/** Refuses a sign-up that can't work, before the slow work of hashing its password. */
fun JdbcTransaction.checkRegistration(req: RegisterRequest, openRegistration: Boolean) {
    checkLength(req.email, MAX_NAME, "Your email address")
    if (!EMAIL.matches(req.email.trim())) badRequest("Enter a valid email address")
    checkNewPassword(req.password)
    if (req.displayName.isBlank()) badRequest("Enter your name")
    checkLength(req.displayName, MAX_NAME, "Your name")
    val code = req.inviteCode?.takeIf { it.isNotBlank() }
    if (code == null && !registrationOpen(openRegistration)) forbidden("Sign-up needs an invite code from someone in your household")
    // The invite first, so only someone who was invited can find out which emails have accounts.
    if (code != null) findInvite(code)
    if (Users.selectAll().where { Users.email.lowerCase() eq req.email.trim().lowercase() }.any()) {
        conflict("An account with that email already exists")
    }
}

/** Creates an account, joining the invite's household if there is one. Returns the user id. */
fun JdbcTransaction.registerUser(req: RegisterRequest, passwordHash: String, openRegistration: Boolean): Long {
    // One sign-up at a time, so two at once can't both be the first user, who needs no invite.
    exec("SELECT pg_advisory_xact_lock($SIGN_UP_LOCK)")
    checkRegistration(req, openRegistration)
    val id = Users.insertAndGetId {
        it[email] = req.email.trim()
        it[displayName] = req.displayName.trim()
        it[Users.passwordHash] = passwordHash
        it[createdAt] = now()
    }.value
    req.inviteCode?.takeIf { it.isNotBlank() }?.let { redeemInvite(it, id) }
    return id
}

/** Any number that nothing else locks on. */
private const val SIGN_UP_LOCK = 7_355_608

/** The id and password hash of the user with this email. */
fun JdbcTransaction.findLogin(email: String): Pair<Long, String>? =
    Users.selectAll().where { Users.email.lowerCase() eq email.trim().lowercase() }.singleOrNull()
        ?.let { it[Users.id].value to it[Users.passwordHash] }

fun JdbcTransaction.passwordHash(userId: Long): String = Users.selectAll().where { Users.id eq userId }.single()[Users.passwordHash]

/** Sets a new password and ends every session, including the one it was changed from. */
fun JdbcTransaction.setPassword(userId: Long, passwordHash: String) {
    Users.update({ Users.id eq userId }) { it[Users.passwordHash] = passwordHash }
    Sessions.deleteWhere { Sessions.userId eq userId }
}

/** Starts a session and returns its token, which only the cookie holds. */
fun JdbcTransaction.createSession(userId: Long): String {
    val token = Tokens.newToken()
    Sessions.insert {
        it[tokenHash] = Tokens.sha256(token)
        it[Sessions.userId] = userId
        it[createdAt] = now()
        it[expiresAt] = realNow().plusDays(SESSION_DAYS)
    }
    return token
}

fun JdbcTransaction.endSession(token: String) {
    val hash = Tokens.sha256(token)
    Sessions.deleteWhere { Sessions.tokenHash eq hash }
}
