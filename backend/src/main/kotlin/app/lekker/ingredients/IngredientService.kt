package app.lekker.ingredients

import app.lekker.auth.Ctx
import app.lekker.core.EventBus
import app.lekker.core.badRequest
import app.lekker.core.db
import app.lekker.recipes.MAX_LINES
import app.lekker.recipes.RECIPES
import app.lekker.shopping.SHOPPING
import app.lekker.units.IngredientLineParser
import org.jetbrains.exposed.v1.jdbc.JdbcTransaction

/** The ingredient library and its aisles. The only way the API and MCP reach this feature's data. */
class IngredientService(private val events: EventBus) {
    suspend fun list(ctx: Ctx) = db { listIngredients(ctx.householdId) }

    suspend fun get(ctx: Ctx, id: Long) = db { getIngredient(ctx.householdId, id) }

    suspend fun create(ctx: Ctx, input: IngredientInput): IngredientDto {
        val created = db { getIngredient(ctx.householdId, createIngredient(ctx.householdId, input)) }
        events.publish(ctx.householdId, INGREDIENTS, created.id)
        return created
    }

    suspend fun update(ctx: Ctx, id: Long, input: IngredientInput): IngredientDto {
        val updated = db {
            updateIngredient(ctx.householdId, id, input)
            getIngredient(ctx.householdId, id)
        }
        events.publish(ctx.householdId, INGREDIENTS, id)
        return updated
    }

    suspend fun delete(ctx: Ctx, id: Long) {
        db { deleteIngredient(ctx.householdId, id) }
        events.publish(ctx.householdId, INGREDIENTS, id)
    }

    /** Folds one ingredient into another, repointing recipes, shopping items, stock and step links. */
    suspend fun merge(ctx: Ctx, id: Long, intoId: Long): IngredientDto {
        val merged = db { mergeIngredient(ctx.householdId, id, intoId) }
        events.publish(ctx.householdId, INGREDIENTS)
        events.publish(ctx.householdId, RECIPES)
        events.publish(ctx.householdId, SHOPPING)
        return merged
    }

    /** Reads written lines into amount, unit and name, matched to the library where it can. */
    suspend fun parseLines(ctx: Ctx, lines: List<String>): List<ParsedLineDto> {
        if (lines.size > MAX_LINES) badRequest("That's more than $MAX_LINES lines")
        val parsed = lines.filter { it.isNotBlank() }.map(IngredientLineParser::parse)
        return db {
            parsed.map { p -> ParsedLineDto(p.amount, p.unit, p.name, p.note, findIngredientByName(ctx.householdId, p.name)) }
        }
    }

    suspend fun categories(ctx: Ctx) = db { listCategories(ctx.householdId) }

    suspend fun createCategory(ctx: Ctx, input: CategoryInput) = categoryChange(ctx) { createCategory(ctx.householdId, input) }

    suspend fun renameCategory(ctx: Ctx, id: Long, input: CategoryInput) = categoryChange(ctx) { renameCategory(ctx.householdId, id, input) }

    suspend fun reorderCategories(ctx: Ctx, ids: List<Long>) = categoryChange(ctx) { reorderCategories(ctx.householdId, ids) }

    suspend fun deleteCategory(ctx: Ctx, id: Long) {
        db { deleteCategory(ctx.householdId, id) }
        events.publish(ctx.householdId, CATEGORIES)
        events.publish(ctx.householdId, INGREDIENTS)
    }

    /** Runs a change to the aisles and returns them all, in order. */
    private suspend fun categoryChange(ctx: Ctx, change: JdbcTransaction.() -> Unit): List<CategoryDto> {
        val list = db {
            change()
            listCategories(ctx.householdId)
        }
        events.publish(ctx.householdId, CATEGORIES)
        return list
    }
}
