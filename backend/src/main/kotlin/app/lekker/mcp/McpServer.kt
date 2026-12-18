package app.lekker.mcp

import app.lekker.auth.Ctx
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
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import org.slf4j.LoggerFactory
import java.net.URI

/**
 * A Model Context Protocol server over Streamable HTTP at POST /api/mcp, so Claude and
 * other assistants can read and change the household's recipes, shopping lists,
 * meal plan and freezer.
 *
 * It is dual-era: modern clients (2026-07-28) send their version in every request's
 * `_meta` and need no handshake; older clients open with `initialize`. Either way it
 * is stateless: every request is answered on its own with a single JSON response,
 * and signed in with a personal API token from Settings.
 */
object Mcp {
    const val MODERN = "2026-07-28"
    val LEGACY = listOf("2025-11-25", "2025-06-18", "2025-03-26")
    val SUPPORTED = listOf(MODERN) + LEGACY
    const val SERVER_VERSION = "1.0.0"

    private const val META_VERSION = "io.modelcontextprotocol/protocolVersion"

    val INSTRUCTIONS = """
        Lekker is a household's recipe book, shopping list, meal planner and freezer/fridge tracker.
        Everything is shared by the household, and changes show up on everyone's phones straight away.
        Amounts are metric by default. Look things up before changing them: use search_recipes to find a
        recipe id, get_shopping_list for item ids, list_storage for what's in the freezer.
    """.trimIndent()

    // JSON-RPC and MCP error codes.
    const val PARSE_ERROR = -32700
    const val INVALID_REQUEST = -32600
    const val METHOD_NOT_FOUND = -32601
    const val INVALID_PARAMS = -32602
    const val HEADER_MISMATCH = -32020
    const val UNSUPPORTED_VERSION = -32022

    private val log = LoggerFactory.getLogger("lekker.mcp")

    private val capabilities = buildJsonObject { putJsonObject("tools") { put("listChanged", false) } }
    private val serverInfo = buildJsonObject {
        put("name", "lekker")
        put("title", "Lekker")
        put("version", SERVER_VERSION)
    }

    class Request(val id: JsonElement?, val method: String, val params: JsonObject, val modern: Boolean)

    /** An answer: a JSON-RPC body and the HTTP status to send it with. */
    class Reply(val status: HttpStatusCode, val body: JsonObject?)

    fun error(id: JsonElement?, code: Int, message: String, data: JsonElement? = null, status: HttpStatusCode = HttpStatusCode.OK) =
        Reply(status, buildJsonObject {
            put("jsonrpc", "2.0")
            put("id", id ?: JsonNull)
            putJsonObject("error") {
                put("code", code)
                put("message", message)
                if (data != null) put("data", data)
            }
        })

    private fun result(req: Request, result: JsonObject) = Reply(HttpStatusCode.OK, buildJsonObject {
        put("jsonrpc", "2.0")
        put("id", req.id ?: JsonNull)
        put("result", if (!req.modern) result else JsonObject(mapOf("resultType" to JsonPrimitive("complete")) + result))
    })

    /** Parses and checks one HTTP request body against its headers. Returns a request or an error reply. */
    fun parse(body: String, headers: (String) -> String?): Any {
        val el = runCatching { json.parseToJsonElement(body) }.getOrNull()
            ?: return error(null, PARSE_ERROR, "Couldn't read that as JSON", status = HttpStatusCode.BadRequest)
        if (el !is JsonObject) return error(null, INVALID_REQUEST, "Send one JSON-RPC message at a time", status = HttpStatusCode.BadRequest)
        val id = el["id"]?.takeIf { it !is JsonNull }
        val method = (el["method"] as? JsonPrimitive)?.contentOrNull
        if (method == null) {
            // A response to something we asked. We never ask, so just acknowledge it.
            if (id != null && (el.containsKey("result") || el.containsKey("error"))) return Reply(HttpStatusCode.Accepted, null)
            return error(id, INVALID_REQUEST, "Missing method", status = HttpStatusCode.BadRequest)
        }
        val params = el["params"] as? JsonObject ?: JsonObject(emptyMap())
        val meta = params["_meta"] as? JsonObject
        val metaVersion = (meta?.get(META_VERSION) as? JsonPrimitive)?.contentOrNull
        val headerVersion = headers("MCP-Protocol-Version")

        if (metaVersion != null) {
            if (metaVersion != MODERN) {
                val data = buildJsonObject {
                    put("supported", JsonArray(SUPPORTED.map { JsonPrimitive(it) }))
                    put("requested", metaVersion)
                }
                return error(id, UNSUPPORTED_VERSION, "Unsupported protocol version", data, HttpStatusCode.BadRequest)
            }
            if (headerVersion != null && headerVersion != metaVersion) {
                return error(id, HEADER_MISMATCH, "MCP-Protocol-Version header doesn't match _meta", status = HttpStatusCode.BadRequest)
            }
            headers("Mcp-Method")?.let {
                if (it != method) return error(id, HEADER_MISMATCH, "Mcp-Method header doesn't match the body", status = HttpStatusCode.BadRequest)
            }
            if (method == "tools/call") headers("Mcp-Name")?.let {
                val name = (params["name"] as? JsonPrimitive)?.contentOrNull
                if (it != name) return error(id, HEADER_MISMATCH, "Mcp-Name header doesn't match the body", status = HttpStatusCode.BadRequest)
            }
        } else if (headerVersion == MODERN && method != "initialize") {
            return error(id, INVALID_REQUEST, "Requests for $MODERN need _meta[\"$META_VERSION\"]", status = HttpStatusCode.BadRequest)
        } else if (headerVersion != null && headerVersion !in SUPPORTED) {
            val data = buildJsonObject {
                put("supported", JsonArray(SUPPORTED.map { JsonPrimitive(it) }))
                put("requested", headerVersion)
            }
            return error(id, UNSUPPORTED_VERSION, "Unsupported protocol version", data, HttpStatusCode.BadRequest)
        }
        // Notifications (no id) need no answer.
        if (id == null) return Reply(HttpStatusCode.Accepted, null)
        return Request(id, method, params, modern = metaVersion != null)
    }

    suspend fun handle(req: Request, ctx: Ctx, tools: McpTools): Reply = when (req.method) {
        "initialize" -> {
            val asked = (req.params["protocolVersion"] as? JsonPrimitive)?.contentOrNull
            result(req, buildJsonObject {
                put("protocolVersion", if (asked in LEGACY) asked else LEGACY.first())
                put("capabilities", capabilities)
                put("serverInfo", serverInfo)
                put("instructions", INSTRUCTIONS)
            })
        }
        "server/discover" -> result(req, buildJsonObject {
            put("supportedVersions", JsonArray(SUPPORTED.map { JsonPrimitive(it) }))
            put("capabilities", capabilities)
            putJsonObject("_meta") { put("io.modelcontextprotocol/serverInfo", serverInfo) }
            put("instructions", INSTRUCTIONS)
            put("ttlMs", 3_600_000)
            put("cacheScope", "private")
        })
        "ping" -> result(req, JsonObject(emptyMap()))
        "tools/list" -> result(req, buildJsonObject {
            put("tools", buildJsonArray { tools.all.forEach { add(it.describe()) } })
            if (req.modern) {
                put("ttlMs", 3_600_000)
                put("cacheScope", "private")
            }
        })
        "tools/call" -> {
            val name = (req.params["name"] as? JsonPrimitive)?.contentOrNull
            val tool = tools.byName[name]
            if (tool == null) {
                error(req.id, INVALID_PARAMS, "Unknown tool: $name")
            } else {
                val args = req.params["arguments"] as? JsonObject ?: JsonObject(emptyMap())
                result(req, call(tool, ctx, args))
            }
        }
        else -> error(req.id, METHOD_NOT_FOUND, "Method not found: ${req.method}",
            status = if (req.modern) HttpStatusCode.NotFound else HttpStatusCode.OK)
    }

    private suspend fun call(tool: McpTool, ctx: Ctx, args: JsonObject): JsonObject {
        val (text, isError) = try {
            json.encodeToString(JsonElement.serializer(), tool.run(ctx, args)) to false
        } catch (e: ApiError) {
            (e.message ?: "That didn't work") to true
        } catch (e: ToolArgumentError) {
            (e.message ?: "Bad arguments") to true
        } catch (e: Exception) {
            log.error("MCP tool ${tool.name} failed", e)
            "Something went wrong in Lekker" to true
        }
        return buildJsonObject {
            put("content", buildJsonArray {
                add(buildJsonObject {
                    put("type", "text")
                    put("text", text)
                })
            })
            put("isError", isError)
        }
    }

    /** Browsers send Origin; only accept our own, to stop other web pages driving the endpoint. */
    fun originAllowed(origin: String, host: String): Boolean {
        val originHost = runCatching { URI(origin).host }.getOrNull() ?: return false
        return originHost.equals(host, ignoreCase = true)
    }
}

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
