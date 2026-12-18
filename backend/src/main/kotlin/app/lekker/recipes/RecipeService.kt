package app.lekker.recipes

import app.lekker.auth.Ctx
import app.lekker.core.EventBus
import app.lekker.core.db
import app.lekker.ingredients.INGREDIENTS
import app.lekker.ingredients.IngredientUsage

/** The recipe book. The only way the API and MCP reach this feature's data. */
class RecipeService(private val events: EventBus) {
    init {
        IngredientUsage.register(RECIPES) { recipeIngredientUsage(it) }
    }

    suspend fun list(ctx: Ctx) = db { listRecipes(ctx.householdId) }

    suspend fun tags(ctx: Ctx) = db { recipeTags(ctx.householdId) }

    suspend fun get(ctx: Ctx, id: Long) = db { getRecipe(ctx.householdId, id) }

    suspend fun create(ctx: Ctx, input: RecipeInput): RecipeDetail {
        val recipe = db { getRecipe(ctx.householdId, saveRecipe(ctx.householdId, ctx.userId, input)) }
        changed(ctx, recipe.id)
        return recipe
    }

    suspend fun update(ctx: Ctx, id: Long, input: RecipeInput): RecipeDetail {
        val recipe = db {
            saveRecipe(ctx.householdId, ctx.userId, input, id)
            getRecipe(ctx.householdId, id)
        }
        changed(ctx, id)
        return recipe
    }

    suspend fun delete(ctx: Ctx, id: Long) {
        db { deleteRecipe(ctx.householdId, id) }
        changed(ctx, id)
    }

    /** Saving a recipe can add ingredients to the library, so both refresh. */
    private fun changed(ctx: Ctx, id: Long) {
        events.publish(ctx.householdId, RECIPES, id)
        events.publish(ctx.householdId, INGREDIENTS)
    }
}
