package app.lekker.auth

import app.lekker.core.badRequest
import app.lekker.core.iso
import app.lekker.core.notFound
import app.lekker.core.now
import app.lekker.core.realNow
import app.lekker.household.HouseholdMembers
import app.lekker.household.Users
import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.dao.id.LongIdTable
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.javatime.timestampWithTimeZone
import org.jetbrains.exposed.v1.jdbc.JdbcTransaction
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

fun JdbcTransaction.listApiTokens(userId: Long, householdId: Long): List<ApiTokenDto> =
    ApiTokens.selectAll()
        .where { (ApiTokens.userId eq userId) and (ApiTokens.householdId eq householdId) }
        .orderBy(ApiTokens.createdAt to SortOrder.DESC)
        .map { ApiTokenDto(it[ApiTokens.id].value, it[ApiTokens.name], it[ApiTokens.createdAt].iso(), it[ApiTokens.lastUsedAt]?.iso()) }

/** Makes a key for this user in this household. The key itself is only returned here; we keep its hash. */
fun JdbcTransaction.createApiToken(userId: Long, householdId: Long, input: ApiTokenInput): NewApiToken {
    val name = input.name.trim().ifBlank { badRequest("Give the token a name") }
    if (name.length > 80) badRequest("Keep the name under 80 characters")
    val token = TOKEN_PREFIX + Tokens.newToken()
    val created = now()
    val id = ApiTokens.insertAndGetId {
        it[ApiTokens.userId] = userId
        it[ApiTokens.householdId] = householdId
        it[ApiTokens.name] = name
        it[tokenHash] = Tokens.sha256(token)
        it[createdAt] = created
    }.value
    return NewApiToken(id, name, created.iso(), token)
}

fun JdbcTransaction.deleteApiToken(userId: Long, id: Long) {
    val n = ApiTokens.deleteWhere { (ApiTokens.id eq id) and (ApiTokens.userId eq userId) }
    if (n == 0) notFound()
}

/**
 * Who a key acts as, or null if it's unknown or its user has left the household
 * it was made in. Each use is stamped so people can see which keys are live.
 */
fun JdbcTransaction.ctxForApiToken(token: String): Ctx? {
    val row = ApiTokens.selectAll().where { ApiTokens.tokenHash eq Tokens.sha256(token) }.singleOrNull() ?: return null
    val householdId = row[ApiTokens.householdId]
    val userId = row[ApiTokens.userId]
    val member = HouseholdMembers.selectAll()
        .where { (HouseholdMembers.householdId eq householdId) and (HouseholdMembers.userId eq userId) }.any()
    if (!member) return null
    val user = Users.selectAll().where { Users.id eq userId }.single()
    ApiTokens.update({ ApiTokens.id eq row[ApiTokens.id] }) { it[lastUsedAt] = realNow() }
    return Ctx(AuthUser(userId, user[Users.email], user[Users.displayName], householdId), householdId, via = row[ApiTokens.name])
}
