package app.lekker.household

import app.lekker.auth.Tokens
import app.lekker.auth.ctx
import app.lekker.auth.loadMe
import app.lekker.auth.redeemInvite
import app.lekker.auth.user
import app.lekker.core.EventBus
import app.lekker.core.badRequest
import app.lekker.core.db
import app.lekker.core.forbidden
import app.lekker.core.iso
import app.lekker.core.notFound
import app.lekker.core.now
import io.ktor.http.HttpStatusCode
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.patch
import io.ktor.server.routing.post
import io.ktor.server.routing.put
import kotlinx.serialization.Serializable
import org.jetbrains.exposed.v1.core.JoinType
import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.insertAndGetId
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update

val UNIT_SYSTEMS = setOf("metric", "imperial", "us")

@Serializable data class CreateHouseholdRequest(val name: String)
@Serializable data class SwitchHouseholdRequest(val householdId: Long)
@Serializable data class JoinHouseholdRequest(val code: String)
@Serializable data class UpdateHouseholdRequest(val name: String? = null, val unitSystem: String? = null)
@Serializable data class Member(val userId: Long, val displayName: String, val email: String, val role: String)
@Serializable data class HouseholdDetail(val id: Long, val name: String, val unitSystem: String, val members: List<Member>)
@Serializable data class Invite(val code: String, val expiresAt: String)

/** Things every new household starts with. Later features register their defaults here. */
object HouseholdSeeds {
    private val seeds = mutableListOf<org.jetbrains.exposed.v1.jdbc.JdbcTransaction.(Long) -> Unit>()
    fun register(seed: org.jetbrains.exposed.v1.jdbc.JdbcTransaction.(Long) -> Unit) { seeds += seed }
    fun run(tx: org.jetbrains.exposed.v1.jdbc.JdbcTransaction, householdId: Long) = seeds.forEach { it(tx, householdId) }
}

fun Route.householdRoutes(events: EventBus) {
    post("/api/households") {
        val user = call.user()
        val req = call.receive<CreateHouseholdRequest>()
        if (req.name.isBlank()) badRequest("Give the household a name")
        val me = db {
            val id = Households.insertAndGetId {
                it[name] = req.name.trim()
                it[unitSystem] = "metric"
                it[createdAt] = now()
            }.value
            HouseholdMembers.insert {
                it[householdId] = id
                it[userId] = user.id
                it[role] = "owner"
                it[joinedAt] = now()
            }
            Users.update({ Users.id eq user.id }) { it[currentHouseholdId] = id }
            HouseholdSeeds.run(this, id)
            loadMe(user.id)
        }
        call.respond(HttpStatusCode.Created, me)
    }

    put("/api/households/current") {
        val user = call.user()
        val req = call.receive<SwitchHouseholdRequest>()
        val me = db {
            val member = HouseholdMembers.selectAll()
                .where { (HouseholdMembers.householdId eq req.householdId) and (HouseholdMembers.userId eq user.id) }.any()
            if (!member) forbidden("You're not in that household")
            Users.update({ Users.id eq user.id }) { it[currentHouseholdId] = req.householdId }
            loadMe(user.id)
        }
        call.respond(me)
    }

    post("/api/households/join") {
        val user = call.user()
        val req = call.receive<JoinHouseholdRequest>()
        val me = db {
            val householdId = redeemInvite(req.code, user.id)
            events.publish(householdId, "household")
            loadMe(user.id)
        }
        call.respond(me)
    }

    get("/api/household") {
        val ctx = call.ctx()
        call.respond(db { householdDetail(ctx.householdId) })
    }

    patch("/api/household") {
        val ctx = call.ctx()
        val req = call.receive<UpdateHouseholdRequest>()
        if (req.unitSystem != null && req.unitSystem !in UNIT_SYSTEMS) badRequest("Unknown unit system")
        if (req.name != null && req.name.isBlank()) badRequest("Give the household a name")
        val detail = db {
            Households.update({ Households.id eq ctx.householdId }) {
                req.name?.let { n -> it[name] = n.trim() }
                req.unitSystem?.let { u -> it[unitSystem] = u }
            }
            householdDetail(ctx.householdId)
        }
        events.publish(ctx.householdId, "household")
        call.respond(detail)
    }

    post("/api/household/invites") {
        val ctx = call.ctx()
        val code = Tokens.newToken(6).replace('-', 'x').replace('_', 'y').uppercase()
        val expires = now().plusDays(7)
        db {
            HouseholdInvites.insert {
                it[HouseholdInvites.code] = code
                it[householdId] = ctx.householdId
                it[createdBy] = ctx.userId
                it[createdAt] = now()
                it[expiresAt] = expires
            }
        }
        call.respond(HttpStatusCode.Created, Invite(code, expires.iso()))
    }

    delete("/api/household/members/{userId}") {
        val ctx = call.ctx()
        val target = call.parameters["userId"]?.toLongOrNull() ?: notFound()
        db {
            val myRole = HouseholdMembers.selectAll()
                .where { (HouseholdMembers.householdId eq ctx.householdId) and (HouseholdMembers.userId eq ctx.userId) }
                .single()[HouseholdMembers.role]
            if (target != ctx.userId && myRole != "owner") forbidden("Only the household owner can remove people")
            HouseholdMembers.deleteWhere {
                (HouseholdMembers.householdId eq ctx.householdId) and (HouseholdMembers.userId eq target)
            }
            Users.update({ (Users.id eq target) and (Users.currentHouseholdId eq ctx.householdId) }) {
                it[currentHouseholdId] = null
            }
        }
        events.publish(ctx.householdId, "household")
        call.respond(HttpStatusCode.NoContent)
    }
}

fun org.jetbrains.exposed.v1.jdbc.JdbcTransaction.householdDetail(householdId: Long): HouseholdDetail {
    val h = Households.selectAll().where { Households.id eq householdId }.singleOrNull() ?: notFound()
    val members = HouseholdMembers.join(Users, JoinType.INNER, HouseholdMembers.userId, Users.id)
        .selectAll().where { HouseholdMembers.householdId eq householdId }
        .orderBy(HouseholdMembers.joinedAt to SortOrder.ASC)
        .map { Member(it[Users.id].value, it[Users.displayName], it[Users.email], it[HouseholdMembers.role]) }
    return HouseholdDetail(householdId, h[Households.name], h[Households.unitSystem], members)
}
