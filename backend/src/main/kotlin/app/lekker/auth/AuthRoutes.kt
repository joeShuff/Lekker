package app.lekker.auth

import app.lekker.core.AppConfig
import app.lekker.core.badRequest
import app.lekker.core.conflict
import app.lekker.core.db
import app.lekker.core.forbidden
import app.lekker.core.now
import app.lekker.core.unauthorized
import app.lekker.household.HouseholdInvites
import app.lekker.household.HouseholdMembers
import app.lekker.household.Households
import app.lekker.household.Sessions
import app.lekker.household.Users
import io.ktor.http.Cookie
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.route
import kotlinx.serialization.Serializable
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

@Serializable
data class RegisterRequest(
    val email: String,
    val password: String,
    val displayName: String,
    val inviteCode: String? = null,
)

@Serializable
data class LoginRequest(val email: String, val password: String)

@Serializable
data class HouseholdSummary(val id: Long, val name: String, val role: String, val unitSystem: String)

@Serializable
data class MeResponse(
    val id: Long,
    val email: String,
    val displayName: String,
    val currentHouseholdId: Long?,
    val households: List<HouseholdSummary>,
)

@Serializable
data class AuthStatus(val registrationOpen: Boolean)

fun JdbcTransaction.loadMe(userId: Long): MeResponse {
    val u = Users.selectAll().where { Users.id eq userId }.single()
    val households = HouseholdMembers.innerJoinHouseholds()
        .selectAll().where { HouseholdMembers.userId eq userId }
        .orderBy(Households.name to SortOrder.ASC)
        .map { HouseholdSummary(it[Households.id].value, it[Households.name], it[HouseholdMembers.role], it[Households.unitSystem]) }
    return MeResponse(u[Users.id].value, u[Users.email], u[Users.displayName], u[Users.currentHouseholdId], households)
}

private fun HouseholdMembers.innerJoinHouseholds() =
    join(Households, org.jetbrains.exposed.v1.core.JoinType.INNER, HouseholdMembers.householdId, Households.id)

/** Adds the user to the household behind a valid invite code. Returns the household id. */
fun JdbcTransaction.redeemInvite(code: String, userId: Long): Long {
    val invite = HouseholdInvites.selectAll()
        .where { (HouseholdInvites.code eq code.trim()) and (HouseholdInvites.expiresAt greater now()) }
        .singleOrNull() ?: badRequest("That invite code is invalid or has expired")
    val householdId = invite[HouseholdInvites.householdId]
    val already = HouseholdMembers.selectAll()
        .where { (HouseholdMembers.householdId eq householdId) and (HouseholdMembers.userId eq userId) }.any()
    if (!already) {
        HouseholdMembers.insert {
            it[HouseholdMembers.householdId] = householdId
            it[HouseholdMembers.userId] = userId
            it[role] = "member"
            it[joinedAt] = now()
        }
    }
    Users.update({ Users.id eq userId }) { it[currentHouseholdId] = householdId }
    return householdId
}

fun Route.authRoutes(config: AppConfig) {
    route("/api/auth") {
        get("/status") {
            val open = config.openRegistration || db { Users.selectAll().empty() }
            call.respond(AuthStatus(open))
        }

        post("/register") {
            val req = call.receive<RegisterRequest>()
            val email = req.email.trim()
            if (!email.contains('@')) badRequest("Enter a valid email address")
            if (req.password.length < 8) badRequest("Password must be at least 8 characters")
            if (req.displayName.isBlank()) badRequest("Enter your name")
            val hash = Passwords.hash(req.password)
            val userId = db {
                val firstUser = Users.selectAll().empty()
                if (!firstUser && !config.openRegistration && req.inviteCode.isNullOrBlank()) {
                    forbidden("Sign-up needs an invite code from someone in your household")
                }
                if (Users.selectAll().where { Users.email.lowerCase() eq email.lowercase() }.any()) {
                    conflict("An account with that email already exists")
                }
                val id = Users.insertAndGetId {
                    it[Users.email] = email
                    it[displayName] = req.displayName.trim()
                    it[passwordHash] = hash
                    it[createdAt] = now()
                }.value
                req.inviteCode?.takeIf { it.isNotBlank() }?.let { redeemInvite(it, id) }
                id
            }
            startSession(call, config, userId)
            call.respond(HttpStatusCode.Created, db { loadMe(userId) })
        }

        post("/login") {
            val req = call.receive<LoginRequest>()
            val row = db {
                Users.selectAll().where { Users.email.lowerCase() eq req.email.trim().lowercase() }.singleOrNull()
            }
            if (row == null || !Passwords.verify(req.password, row[Users.passwordHash])) {
                unauthorized("Wrong email or password")
            }
            val userId = row[Users.id].value
            startSession(call, config, userId)
            call.respond(db { loadMe(userId) })
        }

        post("/logout") {
            call.request.cookies[SESSION_COOKIE]?.let { token ->
                val hash = Tokens.sha256(token)
                db { Sessions.deleteWhere { Sessions.tokenHash eq hash } }
            }
            call.response.cookies.append(sessionCookie(config, "", 0))
            call.respond(HttpStatusCode.NoContent)
        }
    }

    get("/api/me") {
        val user = call.user()
        call.respond(db { loadMe(user.id) })
    }
}

private suspend fun startSession(call: ApplicationCall, config: AppConfig, userId: Long) {
    val token = Tokens.newToken()
    db {
        Sessions.insert {
            it[tokenHash] = Tokens.sha256(token)
            it[Sessions.userId] = userId
            it[createdAt] = now()
            it[expiresAt] = now().plusDays(SESSION_DAYS)
        }
    }
    call.response.cookies.append(sessionCookie(config, token, (SESSION_DAYS * 24 * 3600).toInt()))
}

private fun sessionCookie(config: AppConfig, value: String, maxAge: Int) = Cookie(
    name = SESSION_COOKIE,
    value = value,
    maxAge = maxAge,
    path = "/",
    httpOnly = true,
    secure = config.secureCookies,
    extensions = mapOf("SameSite" to "Lax"),
)
