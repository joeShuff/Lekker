package app.lekker.auth

import app.lekker.core.badRequest
import app.lekker.core.db
import app.lekker.core.iso
import app.lekker.core.notFound
import app.lekker.core.now
import app.lekker.core.unauthorized
import app.lekker.household.HouseholdMembers
import app.lekker.household.Users
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import kotlinx.serialization.Serializable
import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.dao.id.LongIdTable
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.javatime.timestampWithTimeZone
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.insertAndGetId
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update

object ApiTokens : LongIdTable("api_tokens") {
    val userId = long("user_id")
    val householdId = long("household_id")
    val name = text("name")
    val tokenHash = text("token_hash")
    val createdAt = timestampWithTimeZone("created_at")
    val lastUsedAt = timestampWithTimeZone("last_used_at").nullable()
}

/** Tokens start with this so they're easy to spot in config files and secret scanners. */
const val TOKEN_PREFIX = "lk_"

@Serializable
data class ApiTokenDto(val id: Long, val name: String, val createdAt: String, val lastUsedAt: String? = null)

@Serializable
data class NewApiToken(val id: Long, val name: String, val createdAt: String, val token: String)

@Serializable
data class ApiTokenInput(val name: String)

/**
 * The household a bearer token acts in, or a 401. Each token is tied to the
 * household that was current when it was made, and stops working if its user
 * leaves that household.
 */
suspend fun ApplicationCall.bearerCtx(): Ctx {
    val header = request.headers["Authorization"] ?: unauthorized("Send an API token as Authorization: Bearer <token>")
    val token = header.removePrefix("Bearer ").removePrefix("bearer ").trim()
    if (token.isEmpty() || token == header) unauthorized("Send an API token as Authorization: Bearer <token>")
    val hash = Tokens.sha256(token)
    return db {
        val row = ApiTokens.selectAll().where { ApiTokens.tokenHash eq hash }.singleOrNull() ?: return@db null
        val householdId = row[ApiTokens.householdId]
        val userId = row[ApiTokens.userId]
        val member = HouseholdMembers.selectAll()
            .where { (HouseholdMembers.householdId eq householdId) and (HouseholdMembers.userId eq userId) }.any()
        if (!member) return@db null
        val user = Users.selectAll().where { Users.id eq userId }.single()
        ApiTokens.update({ ApiTokens.id eq row[ApiTokens.id] }) { it[lastUsedAt] = now() }
        Ctx(AuthUser(userId, user[Users.email], user[Users.displayName], householdId), householdId)
    } ?: unauthorized("That API token isn't valid any more")
}

fun Route.apiTokenRoutes() {
    get("/api/tokens") {
        val ctx = call.ctx()
        call.respond(db {
            ApiTokens.selectAll()
                .where { (ApiTokens.userId eq ctx.userId) and (ApiTokens.householdId eq ctx.householdId) }
                .orderBy(ApiTokens.createdAt to SortOrder.DESC)
                .map { ApiTokenDto(it[ApiTokens.id].value, it[ApiTokens.name], it[ApiTokens.createdAt].iso(), it[ApiTokens.lastUsedAt]?.iso()) }
        })
    }

    post("/api/tokens") {
        val ctx = call.ctx()
        val name = call.receive<ApiTokenInput>().name.trim().ifBlank { badRequest("Give the token a name") }
        if (name.length > 80) badRequest("Keep the name under 80 characters")
        val token = TOKEN_PREFIX + Tokens.newToken()
        val created = now()
        val id = db {
            ApiTokens.insertAndGetId {
                it[userId] = ctx.userId
                it[householdId] = ctx.householdId
                it[ApiTokens.name] = name
                it[tokenHash] = Tokens.sha256(token)
                it[createdAt] = created
            }.value
        }
        call.respond(HttpStatusCode.Created, NewApiToken(id, name, created.iso(), token))
    }

    delete("/api/tokens/{id}") {
        val ctx = call.ctx()
        val id = call.parameters["id"]?.toLongOrNull() ?: notFound()
        val n = db { ApiTokens.deleteWhere { (ApiTokens.id eq id) and (ApiTokens.userId eq ctx.userId) } }
        if (n == 0) notFound()
        call.respond(HttpStatusCode.NoContent)
    }
}
