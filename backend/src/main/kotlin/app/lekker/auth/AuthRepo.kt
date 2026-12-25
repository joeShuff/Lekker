package app.lekker.auth

import app.lekker.core.badRequest
import app.lekker.core.conflict
import app.lekker.core.forbidden
import app.lekker.core.now
import app.lekker.core.unauthorized
import app.lekker.household.HouseholdMembers
import app.lekker.household.Households
import app.lekker.household.Sessions
import app.lekker.household.Users
import app.lekker.household.features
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

fun JdbcTransaction.loadMe(userId: Long): MeResponse {
    val u = Users.selectAll().where { Users.id eq userId }.single()
    val households = HouseholdMembers.join(Households, JoinType.INNER, HouseholdMembers.householdId, Households.id)
        .selectAll().where { HouseholdMembers.userId eq userId }
        .orderBy(Households.name to SortOrder.ASC)
        .map { HouseholdSummary(it[Households.id].value, it[Households.name], it[HouseholdMembers.role], it[Households.unitSystem], it.features()) }
    return MeResponse(u[Users.id].value, u[Users.email], u[Users.displayName], u[Users.currentHouseholdId], households)
}

/** The user behind a session token's hash, or null when it is unknown or expired. */
fun JdbcTransaction.sessionUser(tokenHash: String): AuthUser? {
    val userId = Sessions.selectAll()
        .where { (Sessions.tokenHash eq tokenHash) and (Sessions.expiresAt greater now()) }
        .singleOrNull()?.get(Sessions.userId) ?: return null
    return Users.selectAll().where { Users.id eq userId }.singleOrNull()?.let {
        AuthUser(it[Users.id].value, it[Users.email], it[Users.displayName], it[Users.currentHouseholdId])
    }
}

/** Anyone may sign up while there are no users yet, or when open registration is on. */
fun JdbcTransaction.registrationOpen(openRegistration: Boolean): Boolean = openRegistration || Users.selectAll().empty()

/** Creates an account, joining the invite's household if there is one. Returns the user id. */
fun JdbcTransaction.registerUser(req: RegisterRequest, openRegistration: Boolean): Long {
    val email = req.email.trim()
    if (!email.contains('@')) badRequest("Enter a valid email address")
    if (req.password.length < 8) badRequest("Password must be at least 8 characters")
    if (req.displayName.isBlank()) badRequest("Enter your name")
    if (!registrationOpen(openRegistration) && req.inviteCode.isNullOrBlank()) {
        forbidden("Sign-up needs an invite code from someone in your household")
    }
    if (Users.selectAll().where { Users.email.lowerCase() eq email.lowercase() }.any()) {
        conflict("An account with that email already exists")
    }
    val id = Users.insertAndGetId {
        it[Users.email] = email
        it[displayName] = req.displayName.trim()
        it[passwordHash] = Passwords.hash(req.password)
        it[createdAt] = now()
    }.value
    req.inviteCode?.takeIf { it.isNotBlank() }?.let { redeemInvite(it, id) }
    return id
}

/** The user with this email and password, or a 401. */
fun JdbcTransaction.checkLogin(req: LoginRequest): Long {
    val row = Users.selectAll().where { Users.email.lowerCase() eq req.email.trim().lowercase() }.singleOrNull()
    if (row == null || !Passwords.verify(req.password, row[Users.passwordHash])) unauthorized("Wrong email or password")
    return row[Users.id].value
}

/** Starts a session and returns its token, which only the cookie holds. */
fun JdbcTransaction.createSession(userId: Long): String {
    val token = Tokens.newToken()
    Sessions.insert {
        it[tokenHash] = Tokens.sha256(token)
        it[Sessions.userId] = userId
        it[createdAt] = now()
        it[expiresAt] = now().plusDays(SESSION_DAYS)
    }
    return token
}

fun JdbcTransaction.endSession(token: String) {
    val hash = Tokens.sha256(token)
    Sessions.deleteWhere { Sessions.tokenHash eq hash }
}
