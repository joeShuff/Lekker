package app.lekker.usesoon

import app.lekker.auth.Ctx
import app.lekker.core.EventBus
import app.lekker.core.badRequest
import app.lekker.core.day
import app.lekker.core.db
import app.lekker.core.now
import app.lekker.stock.STOCK
import java.time.LocalDate

/** What needs eating soon, guessed from shopping. The only way the API and MCP reach this feature's data. */
class UseSoonService(private val events: EventBus) {
    suspend fun list(ctx: Ctx): UseSoonList = db { useSoon(ctx.householdId, LocalDate.now()) }

    /** Says something has all gone. */
    suspend fun used(ctx: Ctx, source: String, id: Long) {
        checkSource(source)
        db { markUsedUp(ctx.householdId, ctx.userId, source, id) }
        changed(ctx, stock = source == "stock")
    }

    /** Leaves something out for [SnoozeRequest.days] days. */
    suspend fun snooze(ctx: Ctx, source: String, id: Long, req: SnoozeRequest) {
        checkSource(source)
        if (req.days !in 1..30) badRequest("Days should be between 1 and 30")
        db { snooze(ctx.householdId, source, id, now().day().plusDays(req.days.toLong())) }
        changed(ctx)
    }

    /** Puts something in the freezer. */
    suspend fun freeze(ctx: Ctx, source: String, id: Long) {
        checkSource(source)
        db { freeze(ctx.householdId, ctx.userId, source, id) }
        changed(ctx, stock = true)
    }

    suspend fun setKeepTime(ctx: Ctx, input: KeepInput) {
        db { setKeepTime(ctx.householdId, input) }
        changed(ctx)
    }

    private fun checkSource(source: String) {
        if (source !in USE_SOON_SOURCES) badRequest("Source must be one of ${USE_SOON_SOURCES.joinToString()}")
    }

    private fun changed(ctx: Ctx, stock: Boolean = false) {
        events.publish(ctx.householdId, USE_SOON)
        if (stock) events.publish(ctx.householdId, STOCK)
    }
}
