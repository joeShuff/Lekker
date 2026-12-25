package app.lekker.auth

import app.lekker.core.AppConfig
import app.lekker.core.GuessLimit
import app.lekker.core.MAX_NAME
import app.lekker.core.db
import app.lekker.core.forbidden
import app.lekker.core.unauthorized
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/** Accounts, sessions and API keys. The only way the API reaches this feature's data. */
class AuthService(private val config: AppConfig) {
    private val guesses = GuessLimit()
    private val hashing = Semaphore(2)

    suspend fun status() = AuthStatus(db { registrationOpen(config.openRegistration) })

    /** Signs a new user up and in. Returns their session token and who they are. */
    suspend fun register(req: RegisterRequest): Pair<String, MeResponse> {
        db { checkRegistration(req, config.openRegistration) }
        val hash = slowly { Passwords.hash(req.password) }
        return db {
            val id = registerUser(req, hash, config.openRegistration)
            createSession(id) to loadMe(id)
        }
    }

    /** Checks a password and starts a session. Returns its token and who they are. */
    suspend fun login(req: LoginRequest): Pair<String, MeResponse> {
        val key = req.email.trim().lowercase()
        if (key.length > MAX_NAME) unauthorized(WRONG_LOGIN)
        guesses.check(key)
        val found = db { findLogin(key) }
        // Checks something either way, so the time it takes doesn't say whether there's an account.
        val right = slowly { Passwords.verify(req.password.takeIf(Passwords::fits) ?: "", found?.second ?: Passwords.decoy) }
        if (found == null || !right) unauthorized(WRONG_LOGIN)
        guesses.reset(key)
        return db { createSession(found.first) to loadMe(found.first) }
    }

    /** Changes a password and signs every device out. Returns a new session's token for the one it was changed on. */
    suspend fun changePassword(user: AuthUser, req: ChangePasswordRequest): String {
        checkNewPassword(req.newPassword)
        // Counted with failed sign-ins, so someone at an unlocked phone gets no more guesses than anyone else.
        val key = user.email.trim().lowercase()
        guesses.check(key)
        val current = db { passwordHash(user.id) }
        val right = Passwords.fits(req.currentPassword) && slowly { Passwords.verify(req.currentPassword, current) }
        if (!right) forbidden("That's not your current password")
        guesses.reset(key)
        val hash = slowly { Passwords.hash(req.newPassword) }
        return db {
            setPassword(user.id, hash)
            createSession(user.id)
        }
    }

    /**
     * Runs a password check or hash, which is slow on purpose: outside any transaction, so it doesn't hold a database
     * connection, and a few at a time, so a flood of sign-ins can't take every processor.
     */
    private suspend fun <T> slowly(work: () -> T): T = hashing.withPermit { withContext(Dispatchers.Default) { work() } }

    suspend fun logout(token: String) = db { endSession(token) }

    suspend fun me(userId: Long) = db { loadMe(userId) }

    suspend fun apiTokens(ctx: Ctx) = db { listApiTokens(ctx.userId, ctx.householdId) }

    suspend fun createApiToken(ctx: Ctx, input: ApiTokenInput) = db { createApiToken(ctx.userId, ctx.householdId, input) }

    suspend fun deleteApiToken(ctx: Ctx, id: Long) = db { deleteApiToken(ctx.userId, id) }

    /** Lookups the request plumbing in Auth.kt needs before any route runs. */
    companion object {
        private const val WRONG_LOGIN = "Wrong email or password"

        suspend fun userForSession(token: String): AuthUser? = db { sessionUser(Tokens.sha256(token)) }

        suspend fun ctxForApiToken(token: String): Ctx? = db { ctxForApiToken(token) }
    }
}
