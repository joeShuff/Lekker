package app.lekker.stock

import app.lekker.auth.Ctx
import app.lekker.core.EventBus
import app.lekker.core.db
import app.lekker.plan.PLAN
import app.lekker.plan.recordLeftovers
import org.jetbrains.exposed.v1.jdbc.JdbcTransaction

/** Storage places and what's in them. The only way the API and MCP reach this feature's data. */
class StockService(private val events: EventBus) {
    // Places

    suspend fun locations(ctx: Ctx) = db { listLocations(ctx.householdId) }

    suspend fun createLocation(ctx: Ctx, input: LocationInput) = locationChange(ctx) { createLocation(ctx.householdId, input) }

    suspend fun updateLocation(ctx: Ctx, id: Long, input: LocationInput) = locationChange(ctx) { updateLocation(ctx.householdId, id, input) }

    suspend fun deleteLocation(ctx: Ctx, id: Long) {
        db { deleteLocation(ctx.householdId, id) }
        events.publish(ctx.householdId, STOCK)
    }

    private suspend fun locationChange(ctx: Ctx, change: JdbcTransaction.() -> Unit): List<LocationDto> {
        val list = db {
            change()
            listLocations(ctx.householdId)
        }
        events.publish(ctx.householdId, STOCK)
        return list
    }

    // Batches

    /** Every batch, or only those in [locationId] or made from [recipeId]. */
    suspend fun items(ctx: Ctx, locationId: Long? = null, recipeId: Long? = null) =
        db { findStock(ctx.householdId, locationId, recipeId) }

    suspend fun get(ctx: Ctx, id: Long) = db { getStockItem(ctx.householdId, id) }

    suspend fun add(ctx: Ctx, input: StockInput): StockItemDto {
        val item = db {
            val id = addStock(ctx.householdId, ctx.userId, input)
            input.mealId?.let { recordLeftovers(ctx.householdId, it, input.quantity, input.unit) }
            getStockItem(ctx.householdId, id)
        }
        events.publish(ctx.householdId, STOCK, item.id)
        if (input.mealId != null) events.publish(ctx.householdId, PLAN, input.mealId)
        return item
    }

    suspend fun update(ctx: Ctx, id: Long, patch: StockPatch): StockItemDto {
        val item = db {
            updateStock(ctx.householdId, ctx.userId, id, patch)
            getStockItem(ctx.householdId, id)
        }
        events.publish(ctx.householdId, STOCK, id)
        return item
    }

    /** Takes [quantity] out of a batch and returns what's left; the batch goes once it's empty. */
    suspend fun use(ctx: Ctx, id: Long, quantity: Double): Double {
        val left = db { useStock(ctx.householdId, ctx.userId, id, quantity) }
        events.publish(ctx.householdId, STOCK, id)
        return left
    }

    suspend fun discard(ctx: Ctx, id: Long) {
        db { discardStock(ctx.householdId, ctx.userId, id) }
        events.publish(ctx.householdId, STOCK, id)
    }

    suspend fun history(ctx: Ctx) = db { stockHistory(ctx.householdId) }
}
