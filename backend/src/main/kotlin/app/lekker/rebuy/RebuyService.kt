package app.lekker.rebuy

import app.lekker.auth.Ctx
import app.lekker.core.EventBus
import app.lekker.core.day
import app.lekker.core.db
import app.lekker.core.now
import app.lekker.shopping.SHOPPING

/**
 * Suggests what to buy again, going by how often it has been bought. The only way the API and MCP reach
 * this feature's data. It changes with every tick and every item added, so it shares shopping's topic.
 */
class RebuyService(private val events: EventBus) {
    suspend fun list(ctx: Ctx): RebuyList = db { rebuyList(ctx.householdId, now().day()) }

    suspend fun snooze(ctx: Ctx, req: RebuySnooze) {
        db { snoozeRebuy(ctx.householdId, req.name, req.days) }
        events.publish(ctx.householdId, SHOPPING)
    }

    suspend fun setHidden(ctx: Ctx, req: RebuyHidden) {
        db { hideRebuy(ctx.householdId, req.name, req.hidden) }
        events.publish(ctx.householdId, SHOPPING)
    }
}
