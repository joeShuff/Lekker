package app.lekker.mcp

import app.lekker.auth.Ctx
import app.lekker.core.EventBus
import app.lekker.core.badRequest
import app.lekker.core.db
import app.lekker.core.notFound
import app.lekker.ingredients.Ingredients
import app.lekker.plan.MealInput
import app.lekker.plan.MealPlan
import app.lekker.plan.PLAN
import app.lekker.plan.SLOTS
import app.lekker.plan.addMeal
import app.lekker.plan.meal
import app.lekker.plan.meals
import app.lekker.plan.parseDate
import app.lekker.recipes.RecipeDetail
import app.lekker.recipes.RecipeIngredientDto
import app.lekker.recipes.RecipeIngredientInput
import app.lekker.recipes.RecipeIngredients
import app.lekker.recipes.RecipeInput
import app.lekker.recipes.RecipeStepInput
import app.lekker.recipes.getRecipe
import app.lekker.recipes.listRecipes
import app.lekker.recipes.saveRecipe
import app.lekker.shopping.PRIORITIES
import app.lekker.shopping.SHOPPING
import app.lekker.shopping.ShoppingItemDto
import app.lekker.shopping.ShoppingItemInput
import app.lekker.shopping.ShoppingItemPatch
import app.lekker.shopping.addItem
import app.lekker.shopping.checkItem
import app.lekker.shopping.getItem
import app.lekker.shopping.listDetail
import app.lekker.shopping.listSummaries
import app.lekker.shopping.patchItem
import app.lekker.shopping.uncheckItem
import app.lekker.stock.STOCK
import app.lekker.stock.StockInput
import app.lekker.stock.StockItemDto
import app.lekker.stock.addStock
import app.lekker.stock.getStockItem
import app.lekker.stock.listLocations
import app.lekker.stock.stockItems
import app.lekker.stock.useStock
import app.lekker.units.IngredientLineParser
import app.lekker.units.Units
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.jetbrains.exposed.v1.core.JoinType
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.select
import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.roundToLong

/** The tools Lekker offers over MCP. Each one reuses the same code as the app's own API. */
class McpTools(private val events: EventBus) {
    val all: List<McpTool> = listOf(
        // Recipes
        McpTool(
            "search_recipes", "Search recipes",
            "Find recipes by words in their name, description, tags or ingredients (all words must match). " +
                "Leave query empty to list every recipe. Returns ids to use with get_recipe.",
            schema(
                "query" to str("Words to look for, e.g. \"chicken curry\" or \"vegetarian\""),
                "limit" to int("Most results to return (default 50)"),
            ),
            readOnly = true,
        ) { ctx, a -> searchRecipes(ctx, a.optString("query"), a.optInt("limit") ?: 50) },
        McpTool(
            "get_recipe", "Get a recipe",
            "A recipe with its ingredients and method. Pass servings to scale every amount, including the ones written into the steps.",
            schema(
                "recipeId" to int("The recipe's id"),
                "servings" to int("Scale to this many servings (default: the recipe's own)"),
                required = listOf("recipeId"),
            ),
            readOnly = true,
        ) { ctx, a ->
            val recipe = db { getRecipe(ctx.householdId, a.long("recipeId")) }
            renderRecipe(recipe, a.optInt("servings"))
        },
        McpTool(
            "create_recipe", "Create a recipe",
            "Add a recipe to the household's book. $RECIPE_FIELDS",
            schema(*recipeProps(), required = listOf("name", "ingredients", "steps")),
        ) { ctx, a ->
            val input = recipeInput(a, base = null)
            val id = db { saveRecipe(ctx.householdId, ctx.userId, input) }
            publishRecipe(ctx, id)
            renderRecipe(db { getRecipe(ctx.householdId, id) }, null)
        },
        McpTool(
            "update_recipe", "Change a recipe",
            "Change an existing recipe. Only the fields you pass change; ingredients and steps, when passed, replace the whole list. " +
                "Get the recipe first so you keep what you don't mean to change. $RECIPE_FIELDS",
            schema("recipeId" to int("The recipe to change"), *recipeProps(), required = listOf("recipeId")),
        ) { ctx, a ->
            val id = a.long("recipeId")
            val base = db { getRecipe(ctx.householdId, id) }
            val input = recipeInput(a, base)
            db { saveRecipe(ctx.householdId, ctx.userId, input, id) }
            publishRecipe(ctx, id)
            renderRecipe(db { getRecipe(ctx.householdId, id) }, null)
        },

        // Shopping
        McpTool(
            "get_shopping_list", "Get the shopping list",
            "What's still to buy on a shopping list, in walking order for its shop, plus the household's other lists. " +
                "Uses the first list unless you pass listId.",
            schema(
                "listId" to int("Which list (default: the first one)"),
                "includeRecent" to bool("Also show items ticked off in the last two weeks"),
            ),
            readOnly = true,
        ) { ctx, a -> shoppingList(ctx, a.optLong("listId"), a.optBool("includeRecent") ?: false) },
        McpTool(
            "add_shopping_items", "Add to the shopping list",
            "Add items to a shopping list. Write each like you would on paper (\"2 l milk\", \"6 eggs\", \"bananas\"); " +
                "amounts and units are read from the text. Adding something already on the list adds to its amount.",
            schema(
                "items" to listOfItems(schema(
                    "text" to str("The item, e.g. \"500 g beef mince\""),
                    "note" to str("A variation or note, e.g. \"free range\" or \"the big tub\""),
                    "priority" to oneOf(PRIORITIES.toList(), "urgent = needed now, optional = only if convenient"),
                    "tags" to strings("Tags such as \"party\""),
                    required = listOf("text"),
                ), "What to add"),
                "listId" to int("Which list (default: the first one)"),
                required = listOf("items"),
            ),
        ) { ctx, a ->
            val listId = a.optLong("listId")
            val inputs = (a.optArray("items") ?: badRequest("items is required")).map { el ->
                val o = el as? JsonObject ?: throw ToolArgumentError("Each item should be an object with text")
                val priority = o.optString("priority")
                if (priority != null && priority !in PRIORITIES) throw ToolArgumentError("priority must be normal, urgent or optional")
                ShoppingItemInput(text = o.string("text"), note = o.optString("note"), priority = priority, tags = o.optStrings("tags"))
            }
            val added = db {
                val list = listId ?: defaultList(ctx)
                inputs.map { addItem(ctx.householdId, ctx.userId, list, it) }.distinct().map { getItem(ctx.householdId, it) }
            }
            events.publish(ctx.householdId, SHOPPING)
            buildJsonObject { put("added", JsonArray(added.map { renderItem(it) })) }
        },
        McpTool(
            "update_shopping_item", "Change a shopping item",
            "Change an item on a shopping list: its name, amount, note or priority, or move it to another list.",
            schema(
                "itemId" to int("The item's id from get_shopping_list"),
                "name" to str("New name"),
                "amount" to num("New amount"),
                "unit" to str("Unit code for the amount, e.g. g, kg, ml, l, tbsp, can"),
                "note" to str("New note or variation (empty string clears it)"),
                "priority" to oneOf(PRIORITIES.toList(), "urgent, optional or normal"),
                "listId" to int("Move it to this list"),
                required = listOf("itemId"),
            ),
        ) { ctx, a ->
            val id = a.long("itemId")
            val noteGiven = a["note"] != null
            val patch = ShoppingItemPatch(
                name = a.optString("name"), amount = a.optDouble("amount"), unit = a.optString("unit"),
                note = if (noteGiven) (a.optString("note") ?: "") else null,
                priority = a.optString("priority"), listId = a.optLong("listId"),
            )
            val item = db { patchItem(ctx.householdId, id, patch); getItem(ctx.householdId, id) }
            events.publish(ctx.householdId, SHOPPING, id)
            renderItem(item)
        },
        McpTool(
            "check_shopping_items", "Tick off shopping items",
            "Tick items off as bought, or untick them with checked=false.",
            schema(
                "itemIds" to ids("Item ids from get_shopping_list"),
                "checked" to bool("true to tick off (default), false to put back on the list"),
                required = listOf("itemIds"),
            ),
        ) { ctx, a ->
            val ids = a.longs("itemIds")
            val check = a.optBool("checked") ?: true
            val items = db {
                ids.map { id ->
                    if (check) checkItem(ctx.householdId, ctx.userId, id, null) else uncheckItem(ctx.householdId, id)
                    getItem(ctx.householdId, id)
                }
            }
            events.publish(ctx.householdId, SHOPPING)
            buildJsonObject { put(if (check) "ticked" else "unticked", JsonArray(items.map { renderItem(it) })) }
        },
        McpTool(
            "add_recipe_to_shopping_list", "Shop for a recipe",
            "Put a recipe's ingredients on a shopping list, scaled to the servings you want. Optional ingredients are left off unless you ask.",
            schema(
                "recipeId" to int("The recipe"),
                "servings" to int("How many servings to shop for (default: the recipe's own)"),
                "includeOptional" to bool("Also add optional ingredients"),
                "listId" to int("Which list (default: the first one)"),
                required = listOf("recipeId"),
            ),
        ) { ctx, a ->
            val listId = a.optLong("listId")
            val added = db {
                val recipe = getRecipe(ctx.householdId, a.long("recipeId"))
                val scale = scaleFor(recipe, a.optInt("servings"))
                val list = listId ?: defaultList(ctx)
                recipe.ingredients.filter { !it.optional || a.optBool("includeOptional") == true }.map {
                    addItem(ctx.householdId, ctx.userId, list, ShoppingItemInput(
                        ingredientId = it.ingredientId, amount = it.amount?.times(scale), unit = it.unit, recipeId = recipe.id,
                    ))
                }.distinct().map { getItem(ctx.householdId, it) }
            }
            events.publish(ctx.householdId, SHOPPING)
            buildJsonObject { put("added", JsonArray(added.map { renderItem(it) })) }
        },

        // Meal plan
        McpTool(
            "get_meal_plan", "Get the meal plan",
            "Planned meals between two dates (inclusive). Defaults to the next 7 days.",
            schema(
                "from" to str("First day, YYYY-MM-DD (default today)"),
                "to" to str("Last day, YYYY-MM-DD (default 6 days after from)"),
            ),
            readOnly = true,
        ) { ctx, a ->
            val from = a.optString("from")?.let { parseDate(it) } ?: LocalDate.now()
            val to = a.optString("to")?.let { parseDate(it) } ?: from.plusDays(6)
            if (to.isBefore(from) || from.plusDays(100).isBefore(to)) badRequest("Ask for up to 100 days at a time")
            val meals = db { meals(ctx.householdId, from, to) }
            buildJsonObject {
                put("from", from.toString())
                put("to", to.toString())
                put("meals", JsonArray(meals.map { m ->
                    buildJsonObject {
                        put("mealId", m.id); put("date", m.date); put("slot", m.slot); put("title", m.title)
                        m.recipeId?.let { put("recipeId", it) }
                        m.stockItemId?.let { put("fromStorageItemId", it) }
                        m.servings?.let { put("servings", it) }
                        m.note?.let { put("note", it) }
                        if (m.done) put("done", true)
                    }
                }))
            }
        },
        McpTool(
            "plan_meal", "Plan a meal",
            "Put a meal on the plan: a recipe, a portion from the freezer or fridge (storageItemId from list_storage), or just a title like \"Takeaway\".",
            schema(
                "date" to str("Day, YYYY-MM-DD"),
                "slot" to oneOf(SLOTS, "Which meal of the day (default dinner)"),
                "recipeId" to int("A recipe to cook"),
                "storageItemId" to int("A freezer or fridge batch to eat"),
                "title" to str("What it's called, if not a recipe or batch"),
                "servings" to int("How many servings"),
                "note" to str("A note"),
                required = listOf("date"),
            ),
        ) { ctx, a ->
            val input = MealInput(
                date = a.string("date"), slot = a.optString("slot") ?: "dinner", title = a.optString("title"),
                recipeId = a.optLong("recipeId"), stockItemId = a.optLong("storageItemId"),
                servings = a.optInt("servings"), note = a.optString("note"),
            )
            val m = db { meal(ctx.householdId, addMeal(ctx.householdId, ctx.userId, input)) }
            events.publish(ctx.householdId, PLAN, m.id)
            buildJsonObject { put("mealId", m.id); put("date", m.date); put("slot", m.slot); put("title", m.title) }
        },
        McpTool(
            "remove_planned_meal", "Remove a planned meal",
            "Take a meal off the plan.",
            schema("mealId" to int("The meal's id from get_meal_plan"), required = listOf("mealId")),
            destructive = true,
        ) { ctx, a ->
            val id = a.long("mealId")
            val n = db { MealPlan.deleteWhere { (MealPlan.id eq id) and (MealPlan.householdId eq ctx.householdId) } }
            if (n == 0) notFound("Meal not found")
            events.publish(ctx.householdId, PLAN, id)
            buildJsonObject { put("removed", id) }
        },

        // Freezer, fridge and cupboard
        McpTool(
            "list_storage", "What's in the freezer",
            "What's in the freezer, fridge and cupboard, with when each batch went in. Quantities without a unit are portions.",
            schema("location" to str("Only this place, e.g. \"freezer\" or the name of a second freezer")),
            readOnly = true,
        ) { ctx, a ->
            val (locations, items) = db { listLocations(ctx.householdId) to stockItems(ctx.householdId) }
            val only = a.optString("location")?.let { findLocation(locations.map { it.id to (it.name to it.kind) }, it) }
            buildJsonObject {
                put("locations", JsonArray(locations.filter { only == null || it.id == only }.map { l ->
                    buildJsonObject {
                        put("locationId", l.id); put("name", l.name); put("kind", l.kind)
                        put("items", JsonArray(items.filter { it.locationId == l.id }.map { renderStock(it) }))
                    }
                }))
            }
        },
        McpTool(
            "add_to_storage", "Put food in the freezer",
            "Record something going into the freezer, fridge or cupboard: leftovers of a recipe, a batch cook, or anything else.",
            schema(
                "name" to str("What it is (not needed when recipeId is given)"),
                "recipeId" to int("The recipe it was made from"),
                "quantity" to num("How many portions, or an amount in unit (default 1 portion)"),
                "unit" to str("Unit code when quantity isn't portions, e.g. g, kg, ml, l"),
                "location" to str("Where it goes: \"freezer\" (default), \"fridge\", \"cupboard\" or a place's name"),
                "note" to str("A note, e.g. \"no chilli\""),
                "addedOn" to str("When it went in, YYYY-MM-DD (default now)"),
            ),
        ) { ctx, a ->
            val item = db {
                val locations = listLocations(ctx.householdId)
                val where = a.optString("location") ?: "freezer"
                val locationId = findLocation(locations.map { it.id to (it.name to it.kind) }, where)
                    ?: badRequest("There's nowhere called $where. Try one of: ${locations.joinToString { it.name }}")
                val id = addStock(ctx.householdId, ctx.userId, StockInput(
                    locationId = locationId, name = a.optString("name"), recipeId = a.optLong("recipeId"),
                    quantity = a.optDouble("quantity") ?: 1.0, unit = a.optString("unit"), note = a.optString("note"),
                    addedAt = a.optString("addedOn"),
                ))
                getStockItem(ctx.householdId, id)
            }
            events.publish(ctx.householdId, STOCK, item.id)
            renderStock(item)
        },
        McpTool(
            "use_from_storage", "Take food out of the freezer",
            "Record eating or throwing out some of a stored batch. The batch disappears once it's all gone.",
            schema(
                "storageItemId" to int("The batch's id from list_storage"),
                "quantity" to num("How much to take (default 1 portion)"),
                required = listOf("storageItemId"),
            ),
            destructive = true,
        ) { ctx, a ->
            val id = a.long("storageItemId")
            val (name, left) = db {
                val item = getStockItem(ctx.householdId, id)
                item.name to useStock(ctx.householdId, ctx.userId, id, a.optDouble("quantity") ?: 1.0)
            }
            events.publish(ctx.householdId, STOCK, id)
            buildJsonObject { put("name", name); put("left", left) }
        },
    )

    val byName = all.associateBy { it.name }

    private fun publishRecipe(ctx: Ctx, id: Long) {
        events.publish(ctx.householdId, "recipes", id)
        events.publish(ctx.householdId, "ingredients")
    }

    private fun org.jetbrains.exposed.v1.jdbc.JdbcTransaction.defaultList(ctx: Ctx): Long =
        listSummaries(ctx.householdId).firstOrNull()?.id ?: badRequest("This household has no shopping lists yet")

    private suspend fun searchRecipes(ctx: Ctx, query: String?, limit: Int): JsonElement {
        val words = query?.lowercase()?.split(Regex("\\s+"))?.filter { it.isNotBlank() } ?: emptyList()
        val (recipes, ingredientNames) = db {
            val recipes = listRecipes(ctx.householdId)
            val names = if (words.isEmpty()) emptyMap() else
                RecipeIngredients.join(Ingredients, JoinType.INNER, RecipeIngredients.ingredientId, Ingredients.id)
                    .select(RecipeIngredients.recipeId, Ingredients.name)
                    .where { Ingredients.householdId eq ctx.householdId }
                    .groupBy({ it[RecipeIngredients.recipeId] }, { it[Ingredients.name].lowercase() })
            recipes to names
        }
        val found = recipes.filter { r ->
            val haystack = listOfNotNull(r.name, r.description).joinToString(" ").lowercase() + " " +
                r.tags.joinToString(" ") + " " + (ingredientNames[r.id]?.joinToString(" ") ?: "")
            words.all { it in haystack }
        }
        return buildJsonObject {
            put("count", found.size)
            put("recipes", JsonArray(found.take(limit.coerceIn(1, 500)).map { r ->
                buildJsonObject {
                    put("recipeId", r.id); put("name", r.name)
                    r.description?.let { put("description", it.take(200)) }
                    put("servings", r.servings)
                    r.totalMinutes?.let { put("totalMinutes", it) }
                    if (r.tags.isNotEmpty()) put("tags", JsonArray(r.tags.map { JsonPrimitive(it) }))
                }
            }))
        }
    }

    private suspend fun shoppingList(ctx: Ctx, listId: Long?, includeRecent: Boolean): JsonElement {
        val (lists, detail) = db {
            val lists = listSummaries(ctx.householdId)
            val id = listId ?: lists.firstOrNull()?.id ?: badRequest("This household has no shopping lists yet")
            lists to listDetail(ctx.householdId, id, null)
        }
        return buildJsonObject {
            put("listId", detail.id)
            put("name", detail.name)
            put("inShopOrder", detail.learnedOrder)
            put("items", JsonArray(detail.items.map { renderItem(it) }))
            if (includeRecent) put("recentlyTicked", JsonArray(detail.recent.map { renderItem(it) }))
            put("otherLists", JsonArray(lists.filter { it.id != detail.id }.map {
                buildJsonObject { put("listId", it.id); put("name", it.name); put("toBuy", it.uncheckedCount) }
            }))
        }
    }

    companion object {
        const val RECIPE_FIELDS =
            "Ingredients are written lines like \"400 g beef mince\" or \"2 cloves garlic, crushed\" (text after a comma becomes the note); " +
                "a line ending in a colon, like \"For the sauce:\", starts a section. " +
                "Steps can link to an ingredient by writing {{Ingredient name}} for the whole amount or {{Ingredient name|100 g}} for part of it, " +
                "so the step's amounts scale with the recipe."

        fun recipeProps(): Array<Pair<String, JsonObject>> = arrayOf(
            "name" to str("Recipe name"),
            "description" to str("A line or two about it"),
            "servings" to int("How many it serves"),
            "prepMinutes" to int("Preparation time in minutes"),
            "cookMinutes" to int("Cooking time in minutes"),
            "tags" to strings("Tags such as \"vegetarian\" or \"batch cook\""),
            "ingredients" to strings("Ingredient lines, in order"),
            "steps" to strings("Method steps, in order"),
            "notes" to str("Tips, variations, storage"),
            "sourceUrl" to str("Where the recipe came from"),
        )

        /** A recipe input from tool arguments, keeping [base]'s values for anything not passed. */
        fun recipeInput(a: JsonObject, base: RecipeDetail?): RecipeInput {
            val ingredients = a.optStrings("ingredients")?.let { parseIngredientLines(it) }
                ?: base?.ingredients?.map { RecipeIngredientInput(it.ingredientId, null, it.amount, it.unit, it.note, it.section, it.optional) }
                ?: emptyList()
            val steps = a.optStrings("steps")?.filter { it.isNotBlank() }?.map { RecipeStepInput(it.trim()) }
                ?: base?.steps?.map { RecipeStepInput(it.text, it.minutes, it.photoId) }
                ?: emptyList()
            val servings = a.optInt("servings") ?: base?.servings ?: 4
            if (servings !in 1..100) throw ToolArgumentError("servings should be between 1 and 100")
            return RecipeInput(
                name = a.optString("name") ?: base?.name ?: throw ToolArgumentError("name is required"),
                description = a.optString("description") ?: base?.description,
                servings = servings,
                prepMinutes = a.optInt("prepMinutes") ?: base?.prepMinutes,
                cookMinutes = a.optInt("cookMinutes") ?: base?.cookMinutes,
                sourceUrl = a.optString("sourceUrl") ?: base?.sourceUrl,
                notes = a.optString("notes") ?: base?.notes,
                tags = a.optStrings("tags") ?: base?.tags ?: emptyList(),
                photoIds = base?.photoIds ?: emptyList(),
                ingredients = ingredients,
                steps = steps,
            )
        }

        fun parseIngredientLines(lines: List<String>): List<RecipeIngredientInput> {
            var section: String? = null
            return lines.mapNotNull { raw ->
                val line = raw.trim()
                when {
                    line.isEmpty() -> null
                    line.endsWith(":") -> { section = line.dropLast(1).trim().ifEmpty { null }; null }
                    else -> {
                        val optional = Regex("""\(optional\)|,\s*optional$""", RegexOption.IGNORE_CASE).containsMatchIn(line)
                        val p = IngredientLineParser.parse(line.replace(Regex("""\s*\(optional\)|,\s*optional$""", RegexOption.IGNORE_CASE), ""))
                        RecipeIngredientInput(name = p.name, amount = p.amount, unit = p.unit, note = p.note, section = section, optional = optional)
                    }
                }
            }
        }

        fun scaleFor(recipe: RecipeDetail, servings: Int?): Double {
            if (servings != null && servings !in 1..100) throw ToolArgumentError("servings should be between 1 and 100")
            return (servings ?: recipe.servings).toDouble() / recipe.servings.coerceAtLeast(1)
        }

        fun number(x: Double): String {
            val rounded = when {
                abs(x) >= 100 -> x.roundToLong().toDouble()
                abs(x) >= 10 -> Math.round(x * 10) / 10.0
                else -> Math.round(x * 100) / 100.0
            }
            return if (rounded % 1.0 == 0.0) rounded.toLong().toString() else rounded.toString()
        }

        /** "400 g beef mince", "2 cloves garlic", "3 onions", "salt". */
        fun amountText(amount: Double?, unit: String?, name: String, plural: String?): String {
            if (amount == null) return name
            val one = abs(amount - 1.0) < 1e-9
            val def = Units[unit]?.takeIf { it.singular.isNotBlank() }
            return if (def != null) {
                "${number(amount)} ${if (one) def.singular else def.plural} $name"
            } else {
                "${number(amount)} ${if (one) name else plural ?: name}"
            }
        }

        private val stepLink = Regex("""\{\{ingredient:(\d+)(?:\|([^|}]*)\|([^}]*))?}}""")

        /** A stored step with its ingredient links written out as scaled amounts. */
        fun stepText(text: String, lines: List<RecipeIngredientDto>, scale: Double): String =
            stepLink.replace(text) { m ->
                val line = lines.firstOrNull { it.ingredientId == m.groupValues[1].toLong() }
                    ?: return@replace m.groupValues[2].let { a -> listOf(a, m.groupValues[3]).filter { it.isNotBlank() }.joinToString(" ") }
                if (m.groups[2] == null) {
                    amountText(line.amount?.times(scale), line.unit, line.name.lowercase(), line.pluralName?.lowercase())
                } else {
                    val part = m.groupValues[2].toDoubleOrNull()
                    amountText(part?.times(scale), m.groupValues[3].ifBlank { null }, line.name.lowercase(), line.pluralName?.lowercase())
                }
            }

        fun renderRecipe(r: RecipeDetail, servings: Int?): JsonElement {
            val scale = scaleFor(r, servings)
            return buildJsonObject {
                put("recipeId", r.id)
                put("name", r.name)
                r.description?.let { put("description", it) }
                put("servings", servings ?: r.servings)
                if (servings != null && servings != r.servings) put("writtenFor", r.servings)
                r.prepMinutes?.let { put("prepMinutes", it) }
                r.cookMinutes?.let { put("cookMinutes", it) }
                if (r.tags.isNotEmpty()) put("tags", JsonArray(r.tags.map { JsonPrimitive(it) }))
                put("ingredients", buildJsonArray {
                    r.ingredients.forEach { i ->
                        val text = buildString {
                            append(amountText(i.amount?.times(scale), i.unit, i.name, i.pluralName))
                            i.note?.let { append(", ").append(it) }
                            if (i.optional) append(" (optional)")
                        }
                        add(buildJsonObject {
                            put("text", text)
                            i.section?.let { put("section", it) }
                            put("ingredientId", i.ingredientId)
                        })
                    }
                })
                put("steps", JsonArray(r.steps.map { JsonPrimitive(stepText(it.text, r.ingredients, scale)) }))
                r.notes?.let { put("notes", it) }
                r.sourceUrl?.let { put("sourceUrl", it) }
            }
        }

        fun renderItem(i: ShoppingItemDto) = buildJsonObject {
            put("itemId", i.id)
            put("text", amountText(i.amount, i.unit, i.name, null))
            i.note?.let { put("note", it) }
            if (i.priority != "normal") put("priority", i.priority)
            if (i.tags.isNotEmpty()) put("tags", JsonArray(i.tags.map { JsonPrimitive(it) }))
            i.categoryName?.let { put("aisle", it) }
            i.recipeName?.let { put("forRecipe", it) }
            i.checkedAt?.let { put("tickedAt", it) }
        }

        fun renderStock(s: StockItemDto) = buildJsonObject {
            put("storageItemId", s.id)
            put("name", s.name)
            put("quantity", number(s.quantity).toDouble())
            put("unit", s.unit ?: "portions")
            put("location", s.locationName)
            put("addedOn", s.addedAt.take(10))
            s.note?.let { put("note", it) }
            s.recipeId?.let { put("recipeId", it) }
        }

        /** A storage place by name, or by kind ("freezer" finds the first freezer). */
        fun findLocation(locations: List<Pair<Long, Pair<String, String>>>, query: String): Long? {
            val q = query.trim().lowercase()
            return locations.firstOrNull { it.second.first.lowercase() == q }?.first
                ?: locations.firstOrNull { it.second.second == q }?.first
                ?: locations.firstOrNull { it.second.first.lowercase().contains(q) }?.first
        }
    }
}
