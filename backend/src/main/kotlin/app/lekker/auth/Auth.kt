package app.lekker.auth

import app.lekker.core.db
import app.lekker.core.now
import app.lekker.core.unauthorized
import app.lekker.core.badRequest
import app.lekker.core.forbidden
import app.lekker.household.HouseholdMembers
import app.lekker.household.Sessions
import app.lekker.household.Users
import at.favre.lib.crypto.bcrypt.BCrypt
import io.ktor.server.application.ApplicationCall
import io.ktor.util.AttributeKey
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.greater
import org.jetbrains.exposed.v1.jdbc.selectAll
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

const val SESSION_COOKIE = "lekker_session"
const val SESSION_DAYS = 90L

data class AuthUser(val id: Long, val email: String, val displayName: String)

/** The signed-in user acting inside one of their households. */
data class Ctx(val user: AuthUser, val householdId: Long) {
    val userId get() = user.id
}

object Passwords {
    fun hash(password: String): String = BCrypt.withDefaults().hashToString(12, password.toCharArray())
    fun verify(password: String, hash: String): Boolean = BCrypt.verifyer().verify(password.toCharArray(), hash).verified
}

object Tokens {
    private val random = SecureRandom()

    fun newToken(bytes: Int = 32): String {
        val b = ByteArray(bytes)
        random.nextBytes(b)
        return Base64.getUrlEncoder().withoutPadding().encodeToString(b)
    }

    fun sha256(value: String): String =
        MessageDigest.getInstance("SHA-256").digest(value.toByteArray()).joinToString("") { "%02x".format(it) }
}

private val userKey = AttributeKey<AuthUser>("lekker.user")

/** The signed-in user, or a 401. */
suspend fun ApplicationCall.user(): AuthUser {
    attributes.getOrNull(userKey)?.let { return it }
    val token = request.cookies[SESSION_COOKIE] ?: unauthorized()
    val hash = Tokens.sha256(token)
    val user = db {
        val userId = Sessions.selectAll()
            .where { (Sessions.tokenHash eq hash) and (Sessions.expiresAt greater now()) }
            .singleOrNull()?.get(Sessions.userId) ?: return@db null
        Users.selectAll().where { Users.id eq userId }.singleOrNull()?.let {
            AuthUser(it[Users.id].value, it[Users.email], it[Users.displayName])
        }
    } ?: unauthorized()
    attributes.put(userKey, user)
    return user
}

/** Which household a request is for: the app sends it with every call, so each device can view a different one. */
const val HOUSEHOLD_HEADER = "X-Household"

/**
 * The signed-in user acting in the household the request names, or a 400/401/403.
 * The household comes from the X-Household header, or `?household=` where a header can't be sent (EventSource).
 */
suspend fun ApplicationCall.ctx(): Ctx {
    val user = user()
    val raw = request.headers[HOUSEHOLD_HEADER] ?: request.queryParameters["household"]
    val householdId = raw?.toLongOrNull() ?: badRequest("Say which household this is for")
    val member = db {
        HouseholdMembers.selectAll()
            .where { (HouseholdMembers.householdId eq householdId) and (HouseholdMembers.userId eq user.id) }
            .any()
    }
    if (!member) forbidden("You're not in that household")
    return Ctx(user, householdId)
}
