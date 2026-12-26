package app.lekker.auth

import app.lekker.core.unauthorized
import app.lekker.core.ApiError
import at.favre.lib.crypto.bcrypt.BCrypt
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.util.AttributeKey
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

const val SESSION_COOKIE = "lekker_session"
const val SESSION_DAYS = 90L

data class AuthUser(val id: Long, val email: String, val displayName: String, val currentHouseholdId: Long?)

/** The signed-in user acting inside one of their households. [via] names the API key when an assistant or Home Assistant acts for them. */
data class Ctx(val user: AuthUser, val householdId: Long, val via: String? = null) {
    val userId get() = user.id
}

object Passwords {
    /** A hash of nothing in particular, to check against when there's no account, so that takes as long as when there is. */
    val decoy: String by lazy { hash(Tokens.newToken()) }

    /** bcrypt reads no more than 72 bytes, and refuses longer passwords. */
    fun fits(password: String) = password.toByteArray().size <= 72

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
    val user = AuthService.userForSession(token) ?: unauthorized()
    attributes.put(userKey, user)
    return user
}

/**
 * Who the request acts as: an API key's user in the key's household when it sends `Authorization: Bearer lk_...`,
 * otherwise the signed-in user in their current household.
 */
suspend fun ApplicationCall.ctx(): Ctx =
    // Only bearer keys: a reverse proxy with its own password sends "Basic ..." alongside the session cookie.
    if (request.headers["Authorization"]?.startsWith("Bearer ", ignoreCase = true) == true) bearerCtx() else sessionCtx()

/** Whether the request would still be let into [householdId], looked up again for one that stays open. */
suspend fun ApplicationCall.stillIn(householdId: Long): Boolean {
    attributes.remove(userKey)
    return try {
        ctx().householdId == householdId
    } catch (e: ApiError) {
        false
    }
}

/**
 * The signed-in user in their current household, or a 401/409. API keys don't count, so a leaked key can't make more
 * keys or change who's in the household. Membership is checked when the household is switched to, and removing a member clears it, so no lookup per request. */
suspend fun ApplicationCall.sessionCtx(): Ctx {
    val user = user()
    val householdId = user.currentHouseholdId
        ?: throw ApiError(HttpStatusCode.Conflict, "Create or join a household first")
    return Ctx(user, householdId)
}
