package app.lekker.auth

import app.lekker.core.AppConfig
import app.lekker.core.db

/** Accounts, sessions and API keys. The only way the API reaches this feature's data. */
class AuthService(private val config: AppConfig) {
    suspend fun status() = AuthStatus(db { registrationOpen(config.openRegistration) })

    /** Signs a new user up and in. Returns their session token and who they are. */
    suspend fun register(req: RegisterRequest): Pair<String, MeResponse> = db {
        val id = registerUser(req, config.openRegistration)
        createSession(id) to loadMe(id)
    }

    /** Checks a password and starts a session. Returns its token and who they are. */
    suspend fun login(req: LoginRequest): Pair<String, MeResponse> = db {
        val id = checkLogin(req)
        createSession(id) to loadMe(id)
    }

    suspend fun logout(token: String) = db { endSession(token) }

    suspend fun me(userId: Long) = db { loadMe(userId) }

    suspend fun apiTokens(ctx: Ctx) = db { listApiTokens(ctx.userId, ctx.householdId) }

    suspend fun createApiToken(ctx: Ctx, input: ApiTokenInput) = db { createApiToken(ctx.userId, ctx.householdId, input) }

    suspend fun deleteApiToken(ctx: Ctx, id: Long) = db { deleteApiToken(ctx.userId, id) }

    /** Lookups the request plumbing in Auth.kt needs before any route runs. */
    companion object {
        suspend fun userForSession(token: String): AuthUser? = db { sessionUser(Tokens.sha256(token)) }

        suspend fun ctxForApiToken(token: String): Ctx? = db { ctxForApiToken(token) }
    }
}
