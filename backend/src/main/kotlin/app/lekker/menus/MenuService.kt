package app.lekker.menus

import app.lekker.auth.Ctx
import app.lekker.core.EventBus
import app.lekker.core.db
import app.lekker.plan.MealDto
import app.lekker.plan.PLAN

/** Saved menus. The only way the API and MCP reach this feature's data. */
class MenuService(private val events: EventBus) {
    suspend fun list(ctx: Ctx) = db { listMenus(ctx.householdId) }

    /** What a menu needs for its own number of people, added up. What comes from the recipes in [make] is made instead of bought. */
    suspend fun ingredients(ctx: Ctx, id: Long, make: Set<Long>) = db { menuIngredients(ctx.householdId, id, make) }

    suspend fun create(ctx: Ctx, input: MenuInput): MenuDto {
        val menu = db { getMenu(ctx.householdId, saveMenu(ctx.householdId, ctx.userId, input)) }
        events.publish(ctx.householdId, MENUS, menu.id)
        if (input.fromMeals.isNotEmpty()) events.publish(ctx.householdId, PLAN)
        return menu
    }

    suspend fun update(ctx: Ctx, id: Long, input: MenuInput): MenuDto {
        val menu = db { getMenu(ctx.householdId, saveMenu(ctx.householdId, ctx.userId, input, id)) }
        events.publish(ctx.householdId, MENUS, id)
        return menu
    }

    /** Deletes the menu. Its recipes, and the times it's on the plan, stay. */
    suspend fun delete(ctx: Ctx, id: Long) {
        db { deleteMenu(ctx.householdId, id) }
        events.publish(ctx.householdId, MENUS, id)
        events.publish(ctx.householdId, PLAN)
    }

    /** Puts a menu's dishes on the plan together. */
    suspend fun plan(ctx: Ctx, id: Long, input: PlanMenuInput): List<MealDto> {
        val meals = db { planMenu(ctx.householdId, ctx.userId, id, input) }
        events.publish(ctx.householdId, PLAN)
        return meals
    }
}
