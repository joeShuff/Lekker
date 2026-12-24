package app.lekker.plan

import app.lekker.auth.Ctx
import app.lekker.core.EventBus
import app.lekker.core.db
import app.lekker.stock.STOCK
import org.jetbrains.exposed.v1.jdbc.JdbcTransaction
import java.time.LocalDate

/** The meal plan. The only way the API and MCP reach this feature's data. */
class MealPlanService(private val events: EventBus) {
    suspend fun meals(ctx: Ctx, from: LocalDate, to: LocalDate): List<MealDto> {
        checkRange(from, to)
        return db { meals(ctx.householdId, from, to) }
    }

    /** What the planned recipes between two dates need, summed and scaled. */
    suspend fun ingredients(ctx: Ctx, from: LocalDate, to: LocalDate, mealIds: Set<Long>? = null, make: Set<Long> = emptySet()) =
        db { plannedIngredients(ctx.householdId, from, to, mealIds, make) }

    /** What one recipe needs, whether or not it's planned. */
    suspend fun recipeIngredients(ctx: Ctx, recipeId: Long, servings: Int?, make: Set<Long>) =
        db { recipeIngredients(ctx.householdId, recipeId, servings, make) }

    /** The times a recipe was eaten, newest first. */
    suspend fun history(ctx: Ctx, recipeId: Long) = db { recipeHistory(ctx.householdId, recipeId, LocalDate.now()) }

    /** The last day each recipe was eaten. */
    suspend fun lastEaten(ctx: Ctx) = db { lastEaten(ctx.householdId, LocalDate.now()) }

    suspend fun add(ctx: Ctx, input: MealInput): MealDto {
        val meal = db { meal(ctx.householdId, addMeal(ctx.householdId, ctx.userId, input)) }
        events.publish(ctx.householdId, PLAN, meal.id)
        return meal
    }

    /** Dinners that would suit the nights asked for. Nothing is planned. */
    suspend fun suggest(ctx: Ctx, req: SuggestRequest) = db { suggestMeals(ctx.householdId, LocalDate.now(), req) }

    /** Plans several meals in one go, on nights that are still empty. */
    suspend fun addAll(ctx: Ctx, input: MealsInput): List<MealDto> {
        val meals = db {
            addMeals(ctx.householdId, ctx.userId, input.meals)
            val dates = input.meals.map { parseDate(it.date) }
            meals(ctx.householdId, dates.min(), dates.max())
        }
        events.publish(ctx.householdId, PLAN)
        return meals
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

    /** When each saved menu was last eaten, and when it's next planned. */
    suspend fun menuDays(ctx: Ctx) = db { menuDays(ctx.householdId, LocalDate.now()) }

    /** Changes a whole menu on the plan. Returns its dishes. */
    suspend fun updateMenu(ctx: Ctx, id: Long, patch: PlannedMenuPatch): List<MealDto> =
        changeMenu(ctx, id) { updatePlannedMenu(ctx.householdId, id, patch) }

    /** Moves a whole menu to another day, optionally swapping it with what's planned there. */
    suspend fun moveMenu(ctx: Ctx, id: Long, req: MoveRequest): List<MealDto> =
        changeMenu(ctx, id) { movePlannedMenu(ctx.householdId, id, req) }

    /** Marks every dish of a menu done or not. */
    suspend fun menuDone(ctx: Ctx, id: Long, req: DoneRequest): List<MealDto> {
        var usedStock = false
        val dishes = changeMenu(ctx, id) {
            plannedMenuMeals(ctx.householdId, id).forEach { if (markDone(ctx.householdId, ctx.userId, it.id, req)) usedStock = true }
        }
        if (usedStock) events.publish(ctx.householdId, STOCK)
        return dishes
    }

    suspend fun deleteMenu(ctx: Ctx, id: Long) {
        db { deletePlannedMenu(ctx.householdId, id) }
        events.publish(ctx.householdId, PLAN)
    }

    private suspend fun changeMenu(ctx: Ctx, id: Long, change: JdbcTransaction.() -> Unit): List<MealDto> {
        val dishes = db {
            change()
            plannedMenuMeals(ctx.householdId, id)
        }
        events.publish(ctx.householdId, PLAN)
        return dishes
    }
}
