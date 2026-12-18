package app.lekker.household

import app.lekker.auth.Ctx
import app.lekker.auth.MeResponse
import app.lekker.auth.loadMe
import app.lekker.core.EventBus
import app.lekker.core.db

const val HOUSEHOLD = "household"

/** Households, switching between them, invites and members. The only way the API reaches this feature's data. */
class HouseholdService(private val events: EventBus) {
    /** Starts a household and makes it the user's current one. */
    suspend fun create(userId: Long, name: String): MeResponse = db {
        createHousehold(userId, name)
        loadMe(userId)
    }

    suspend fun switch(userId: Long, householdId: Long): MeResponse = db {
        switchHousehold(userId, householdId)
        loadMe(userId)
    }

    /** Joins the household behind an invite code and makes it current. */
    suspend fun join(userId: Long, code: String): MeResponse {
        val (householdId, me) = db { redeemInvite(code, userId) to loadMe(userId) }
        events.publish(householdId, HOUSEHOLD)
        return me
    }

    suspend fun detail(ctx: Ctx) = db { householdDetail(ctx.householdId) }

    suspend fun update(ctx: Ctx, req: UpdateHouseholdRequest): HouseholdDetail {
        val detail = db {
            updateHousehold(ctx.householdId, req)
            householdDetail(ctx.householdId)
        }
        events.publish(ctx.householdId, HOUSEHOLD)
        return detail
    }

    suspend fun invite(ctx: Ctx) = db { createInvite(ctx.householdId, ctx.userId) }

    /** Removes someone (or yourself) from the household. Only the owner can remove others. */
    suspend fun removeMember(ctx: Ctx, userId: Long) {
        db { removeMember(ctx.householdId, ctx.userId, userId) }
        events.publish(ctx.householdId, HOUSEHOLD)
    }
}
