package app.lekker.plan

import app.lekker.auth.Ctx
import app.lekker.core.EventBus
import app.lekker.core.badRequest
import app.lekker.core.db
import app.lekker.photos.PhotoService
import app.lekker.stock.STOCK
import java.time.LocalDate

/** The meal plan. The only way the API and MCP reach this feature's data. */
class MealPlanService(private val events: EventBus, private val photos: PhotoService) {
    /** The first meal planned in this slot on this day, with a photo link that works without signing in. */
    suspend fun dayMeal(ctx: Ctx, date: LocalDate, slot: String): DayMeal {
        if (slot !in SLOTS) badRequest("Slot is one of ${SLOTS.joinToString()}")
        val meal = db { meals(ctx.householdId, date, date) }.firstOrNull { it.slot == slot }
            ?: return DayMeal(date.toString(), slot)
        return DayMeal(
            date = meal.date,
            slot = meal.slot,
            title = meal.title,
            mealId = meal.id,
            recipeId = meal.recipeId,
            imageUrl = meal.coverPhotoId?.let { photos.sharedUrl(ctx.householdId, it) },
        )
    }


    suspend fun meals(ctx: Ctx, from: LocalDate, to: LocalDate): List<MealDto> {
        checkRange(from, to)
        return db { meals(ctx.householdId, from, to) }
    }

    /** What the planned recipes between two dates need, summed and scaled. */
    suspend fun ingredients(ctx: Ctx, from: LocalDate, to: LocalDate) = db { plannedIngredients(ctx.householdId, from, to) }

    /** The times a recipe was eaten, newest first. */
    suspend fun history(ctx: Ctx, recipeId: Long) = db { recipeHistory(ctx.householdId, recipeId, LocalDate.now()) }

    /** The last day each recipe was eaten. */
    suspend fun lastEaten(ctx: Ctx) = db { lastEaten(ctx.householdId, LocalDate.now()) }

    suspend fun add(ctx: Ctx, input: MealInput): MealDto {
        val meal = db { meal(ctx.householdId, addMeal(ctx.householdId, ctx.userId, input)) }
        events.publish(ctx.householdId, PLAN, meal.id)
        return meal
    }

    suspend fun update(ctx: Ctx, id: Long, patch: MealPatch): MealDto {
        val meal = db {
            updateMeal(ctx.householdId, id, patch)
            meal(ctx.householdId, id)
        }
        events.publish(ctx.householdId, PLAN, id)
        return meal
    }

    /** Moves a meal to another day, optionally swapping it with what's planned there. */
    suspend fun move(ctx: Ctx, id: Long, req: MoveRequest): MealDto {
        val meal = db {
            moveMeal(ctx.householdId, id, req)
            meal(ctx.householdId, id)
        }
        events.publish(ctx.householdId, PLAN, id)
        return meal
    }

    /** Marks a meal done or not; a freezer meal marked done uses its portions. */
    suspend fun done(ctx: Ctx, id: Long, req: DoneRequest): MealDto {
        val (meal, usedStock) = db {
            val used = markDone(ctx.householdId, ctx.userId, id, req)
            meal(ctx.householdId, id) to used
        }
        events.publish(ctx.householdId, PLAN, id)
        if (usedStock) events.publish(ctx.householdId, STOCK)
        return meal
    }

    suspend fun delete(ctx: Ctx, id: Long) {
        db { deleteMeal(ctx.householdId, id) }
        events.publish(ctx.householdId, PLAN, id)
    }
}
