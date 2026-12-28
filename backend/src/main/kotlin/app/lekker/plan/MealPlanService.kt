package app.lekker.plan

import app.lekker.auth.Ctx
import app.lekker.core.EventBus
import app.lekker.core.db
import app.lekker.stock.STOCK
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/** The meal plan. The only way the API and MCP reach this feature's data. */
class MealPlanService(private val events: EventBus) {
    /** Choosing dinners keeps a processor busy, so only a couple are chosen at once. */
    private val choosing = Semaphore(2)

    suspend fun meals(ctx: Ctx, from: LocalDate, to: LocalDate): List<MealDto> {
        checkRange(from, to)
        return db { meals(ctx.householdId, from, to) }
    }

    /** What the planned recipes between two dates need, summed and scaled. */
    suspend fun ingredients(ctx: Ctx, from: LocalDate, to: LocalDate, mealIds: Set<Long>? = null, make: Set<Long> = emptySet()): List<PlannedIngredient> {
        checkRange(from, to)
        return db { plannedIngredients(ctx.householdId, from, to, mealIds, make) }
    }

    /** What one recipe needs, whether or not it's planned. */
    suspend fun recipeIngredients(ctx: Ctx, recipeId: Long, servings: Int?, make: Set<Long>) =
        db { recipeIngredients(ctx.householdId, recipeId, servings, make) }

    /** The times a recipe was eaten, newest first. */
    suspend fun history(ctx: Ctx, recipeId: Long) = db { recipeHistory(ctx.householdId, recipeId, LocalDate.now()) }

    /** The last day each recipe was eaten. */
    suspend fun lastEaten(ctx: Ctx) = db { lastEaten(ctx.householdId, LocalDate.now()) }

    /** What happened to a planned meal, newest first. */
    suspend fun mealHistory(ctx: Ctx, id: Long) = db { mealHistory(ctx.householdId, id) }

    /** What happened on the plan lately, newest first. */
    suspend fun changes(ctx: Ctx) = db { planHistory(ctx.householdId) }

    /** Does the opposite of something in the plan's history, if nothing since gets in the way. */
    suspend fun undo(ctx: Ctx, eventId: Long) {
        val stockChanged = db { undoMealEvent(ctx, eventId) }
        events.publish(ctx.householdId, PLAN)
        if (stockChanged) events.publish(ctx.householdId, STOCK)
    }

    suspend fun add(ctx: Ctx, input: MealInput): MealDto {
        val meal = db {
            val id = addMeal(ctx.householdId, ctx.userId, input)
            recordPlanned(ctx, id)
            meal(ctx.householdId, id)
        }
        events.publish(ctx.householdId, PLAN, meal.id)
        return meal
    }

    /** Dinners that would suit the nights asked for. Nothing is planned. */
    suspend fun suggest(ctx: Ctx, req: SuggestRequest): List<SuggestedMeal> {
        val choose = db { suggestMeals(ctx.householdId, LocalDate.now(), req) }
        return choosing.withPermit { withContext(Dispatchers.Default) { choose() } }
    }

    /** Plans several meals in one go, on nights that are still empty. */
    suspend fun addAll(ctx: Ctx, input: MealsInput): List<MealDto> {
        val meals = db {
            addMeals(ctx, input.meals)
            val dates = input.meals.map { parseDate(it.date) }
            meals(ctx.householdId, dates.min(), dates.max())
        }
        events.publish(ctx.householdId, PLAN)
        return meals
    }

    suspend fun update(ctx: Ctx, id: Long, patch: MealPatch): MealDto {
        val meal = db {
            recordingChanges(ctx, id) { updateMeal(ctx.householdId, id, patch) }
            meal(ctx.householdId, id)
        }
        events.publish(ctx.householdId, PLAN, id)
        return meal
    }

    /** Moves a meal to another day, optionally swapping it with what's planned there. */
    suspend fun move(ctx: Ctx, id: Long, req: MoveRequest): MealDto {
        val meal = db {
            moveMeal(ctx, id, req)
            meal(ctx.householdId, id)
        }
        events.publish(ctx.householdId, PLAN, id)
        return meal
    }

    /** Marks a meal done or not; a freezer meal marked done uses its portions. */
    suspend fun done(ctx: Ctx, id: Long, req: DoneRequest): MealDto {
        val (meal, usedStock) = db {
            val used = markDone(ctx, id, req)
            meal(ctx.householdId, id) to used
        }
        events.publish(ctx.householdId, PLAN, id)
        if (usedStock) events.publish(ctx.householdId, STOCK)
        return meal
    }

    suspend fun delete(ctx: Ctx, id: Long) {
        db { deleteMeal(ctx, id) }
        events.publish(ctx.householdId, PLAN, id)
    }
}
