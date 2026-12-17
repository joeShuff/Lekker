package app.lekker.auth

import app.lekker.core.db
import app.lekker.core.now
import app.lekker.core.unauthorized
import app.lekker.core.ApiError
import app.lekker.household.HouseholdMembers
import app.lekker.household.Sessions
import app.lekker.household.Users
import at.favre.lib.crypto.bcrypt.BCrypt
import io.ktor.http.HttpStatusCode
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

data class AuthUser(val id: Long, val email: String, val displayName: String, val currentHouseholdId: Long?)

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
            AuthUser(it[Users.id].value, it[Users.email], it[Users.displayName], it[Users.currentHouseholdId])
        }
    } ?: unauthorized()
    attributes.put(userKey, user)
    return user
}

/** The signed-in user in their current household, or a 401/409. */
suspend fun ApplicationCall.ctx(): Ctx {
    val user = user()
    val householdId = user.currentHouseholdId
        ?: throw ApiError(HttpStatusCode.Conflict, "Create or join a household first")
    val member = db {
        HouseholdMembers.selectAll()
            .where { (HouseholdMembers.householdId eq householdId) and (HouseholdMembers.userId eq user.id) }
            .any()
    }
    if (!member) throw ApiError(HttpStatusCode.Conflict, "Create or join a household first")
    return Ctx(user, householdId)
}
