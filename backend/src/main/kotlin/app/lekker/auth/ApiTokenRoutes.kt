package app.lekker.auth

import app.lekker.core.longParam
import app.lekker.core.unauthorized
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.post

/**
 * The household a bearer token acts in, or a 401. Each token is tied to the
 * household that was current when it was made.
 */
suspend fun ApplicationCall.bearerCtx(): Ctx {
    val header = request.headers["Authorization"] ?: unauthorized("Send an API token as Authorization: Bearer <token>")
    val token = header.removePrefix("Bearer ").removePrefix("bearer ").trim()
    if (token.isEmpty() || token == header) unauthorized("Send an API token as Authorization: Bearer <token>")
    return AuthService.ctxForApiToken(token) ?: unauthorized("That API token isn't valid any more")
}

/** An API token's household when the request sends one, otherwise the signed-in user's. */
suspend fun ApplicationCall.tokenOrSessionCtx(): Ctx =
    if (request.headers["Authorization"] != null) bearerCtx() else ctx()

/** Personal API keys for assistants, made and revoked in Settings. */
fun Route.apiTokenRoutes(auth: AuthService) {
    get("/api/tokens") {
        call.respond(auth.apiTokens(call.ctx()))
    }

    post("/api/tokens") {
        val ctx = call.ctx()
        call.respond(HttpStatusCode.Created, auth.createApiToken(ctx, call.receive<ApiTokenInput>()))
    }

    delete("/api/tokens/{id}") {
        auth.deleteApiToken(call.ctx(), call.longParam())
        call.respond(HttpStatusCode.NoContent)
    }
}
