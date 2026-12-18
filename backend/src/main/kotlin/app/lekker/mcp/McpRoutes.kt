package app.lekker.mcp

import app.lekker.auth.bearerCtx
import app.lekker.core.ApiError
import app.lekker.core.EventBus
import app.lekker.json
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.request.host
import io.ktor.server.request.receiveText
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.response.respondText
import io.ktor.server.routing.Route
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import kotlinx.serialization.json.JsonObject

/** The MCP endpoint: Streamable HTTP, one JSON response per request, signed in with an API key. */
fun Route.mcpRoutes(events: EventBus) {
    val tools = McpTools(events)

    suspend fun ApplicationCall.send(reply: Mcp.Reply) {
        if (reply.body == null) respond(reply.status, "") else
            respondText(json.encodeToString(JsonObject.serializer(), reply.body), ContentType.Application.Json, reply.status)
    }

    post("/api/mcp") {
        val origin = call.request.headers[HttpHeaders.Origin]
        if (origin != null && !Mcp.originAllowed(origin, call.request.host())) {
            call.send(Mcp.error(null, Mcp.INVALID_REQUEST, "Origin not allowed", status = HttpStatusCode.Forbidden))
            return@post
        }
        val ctx = try {
            call.bearerCtx()
        } catch (e: ApiError) {
            call.response.header(HttpHeaders.WWWAuthenticate, "Bearer realm=\"lekker\"")
            call.send(Mcp.error(null, Mcp.INVALID_REQUEST, e.message ?: "Unauthorised", status = HttpStatusCode.Unauthorized))
            return@post
        }
        when (val parsed = Mcp.parse(call.receiveText()) { call.request.headers[it] }) {
            is Mcp.Reply -> call.send(parsed)
            is Mcp.Request -> call.send(Mcp.handle(parsed, ctx, tools))
        }
    }

    // No server-to-client stream and no sessions to end.
    get("/api/mcp") {
        call.response.header(HttpHeaders.Allow, "POST")
        call.respond(HttpStatusCode.MethodNotAllowed, "")
    }
    delete("/api/mcp") {
        call.response.header(HttpHeaders.Allow, "POST")
        call.respond(HttpStatusCode.MethodNotAllowed, "")
    }
}
