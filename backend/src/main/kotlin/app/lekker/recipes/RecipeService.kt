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

    /** Recipes whose name, description, tags or ingredients contain every word of the query. */
    suspend fun search(ctx: Ctx, query: String?): List<RecipeSummary> {
        val words = query?.lowercase()?.split(Regex("\\s+"))?.filter { it.isNotBlank() } ?: emptyList()
        val (recipes, ingredientNames) = db {
            listRecipes(ctx.householdId) to (if (words.isEmpty()) emptyMap() else recipeIngredientNames(ctx.householdId))
        }
        return recipes.filter { r ->
            val haystack = listOfNotNull(r.name, r.description).joinToString(" ").lowercase() + " " +
                r.tags.joinToString(" ") + " " + (ingredientNames[r.id]?.joinToString(" ") ?: "")
            words.all { it in haystack }
        }
    }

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

    suspend fun share(ctx: Ctx, id: Long) = db { recipeShare(ctx.householdId, id) }

    /** Gives the recipe a public link, or returns the one it has. */
    suspend fun startSharing(ctx: Ctx, id: Long): RecipeShare {
        val share = db { shareRecipe(ctx.householdId, ctx.userId, id) }
        events.publish(ctx.householdId, RECIPES, id)
        return share
    }

    /** Ends the public link for good: sharing again makes a new one. */
    suspend fun stopSharing(ctx: Ctx, id: Long) {
        db { unshareRecipe(ctx.householdId, id) }
        events.publish(ctx.householdId, RECIPES, id)
    }

    /** The recipe behind a public link, for anyone. */
    suspend fun shared(token: String) = db { sharedRecipe(token) }

    suspend fun sharedPhotoHousehold(token: String, photoId: Long) = db { sharedPhotoHousehold(token, photoId) }

    /** Saving a recipe can add ingredients to the library, so both refresh. */
    private fun changed(ctx: Ctx, id: Long) {
        events.publish(ctx.householdId, RECIPES, id)
        events.publish(ctx.householdId, INGREDIENTS)
    }
}
