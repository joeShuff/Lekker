package app.lekker.mcp

import app.lekker.Services
import app.lekker.auth.Ctx
import app.lekker.core.badRequest
import app.lekker.plan.MealInput
import app.lekker.plan.SLOTS
import app.lekker.plan.parseDate
import app.lekker.recipes.RecipeDetail
import app.lekker.recipes.RecipeIngredientDto
import app.lekker.recipes.RecipeIngredientInput
import app.lekker.recipes.RecipeInput
import app.lekker.recipes.RecipeStepInput
import app.lekker.recipes.StepLinks
import app.lekker.recipes.keepingLinks
import app.lekker.shopping.PRIORITIES
import app.lekker.shopping.PurchaseDto
import app.lekker.shopping.ShoppingItemDto
import app.lekker.shopping.ShoppingItemInput
import app.lekker.shopping.ShoppingItemPatch
import app.lekker.stock.StockInput
import app.lekker.stock.StockItemDto
import app.lekker.units.IngredientLineParser
import app.lekker.units.Units
import kotlin.math.abs
import kotlin.math.roundToLong
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.time.LocalDate

/** The tools Lekker offers over MCP. Each one reuses the same code as the app's own API. */
class McpTools(services: Services) {
    private val recipes = services.recipes
    private val shopping = services.shopping
    private val plan = services.plan
    private val stock = services.stock
    private val ingredients = services.ingredients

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
            renderRecipe(recipes.get(ctx, a.long("recipeId")), a.optInt("servings"))
        },
        McpTool(
            "create_recipe", "Create a recipe",
            "Add a recipe to the household's book. $RECIPE_FIELDS",
            schema(*recipeProps(), required = listOf("name", "ingredients", "steps")),
        ) { ctx, a ->
            renderRecipe(recipes.create(ctx, recipeInput(a, base = null)), null)
        },
        McpTool(
            "update_recipe", "Change a recipe",
            "Change an existing recipe. Only the fields you pass change; ingredients and steps, when passed, replace the whole list. " +
                "Get the recipe first so you keep what you don't mean to change. $RECIPE_FIELDS",
            schema("recipeId" to int("The recipe to change"), *recipeProps(), required = listOf("recipeId")),
        ) { ctx, a ->
            val id = a.long("recipeId")
            val input = recipeInput(a, recipes.get(ctx, id))
            renderRecipe(recipes.update(ctx, id, input), null)
        },

        // Ingredient library
        McpTool(
            "list_ingredients", "List ingredients",
            "The household's ingredient library, with how many recipes, shopping items and stored batches use each one. " +
                "Use it to find duplicates or junk entries to tidy up.",
            schema(
                "query" to str("Only ingredients whose name contains this text"),
                "unusedOnly" to bool("Only ingredients nothing uses any more"),
            ),
            readOnly = true,
        ) { ctx, a ->
            val q = a.optString("query")?.trim()?.lowercase()
            val unusedOnly = a.optBool("unusedOnly") ?: false
            val found = ingredients.list(ctx).filter {
                (q.isNullOrEmpty() || q in it.name.lowercase() || it.pluralName?.lowercase()?.contains(q) == true) &&
                    (!unusedOnly || it.usageCount == 0)
            }
            buildJsonObject {
                put("count", found.size)
                put("ingredients", JsonArray(found.map { i ->
                    buildJsonObject {
                        put("ingredientId", i.id); put("name", i.name)
                        i.pluralName?.let { put("pluralName", it) }
                        i.defaultUnit?.let { put("defaultUnit", it) }
                        i.categoryName?.let { put("aisle", it) }
                        if (i.bulkStored) put("bulkStored", true)
                        put("usedIn", i.usageCount)
                    }
                }))
            }
        },
        McpTool(
            "merge_ingredients", "Merge two ingredients",
            "Fold one ingredient into another: every recipe line, shopping item, stored batch and step link that used it " +
                "uses the other one instead, and the first is removed. Lines keep their own amount and unit, so fix any " +
                "line whose amount is wrong first (with update_recipe).",
            schema(
                "ingredientId" to int("The ingredient to fold in and remove"),
                "intoId" to int("The ingredient to keep"),
                required = listOf("ingredientId", "intoId"),
            ),
            destructive = true,
        ) { ctx, a ->
            val kept = ingredients.merge(ctx, a.long("ingredientId"), a.long("intoId"))
            buildJsonObject { put("mergedInto", kept.id); put("name", kept.name); put("usedIn", kept.usageCount) }
        },
        McpTool(
            "delete_ingredient", "Delete an ingredient",
            "Remove an ingredient from the library. Only works once nothing uses it; otherwise fix the recipes or merge it.",
            schema("ingredientId" to int("The ingredient to delete"), required = listOf("ingredientId")),
            destructive = true,
        ) { ctx, a ->
            val id = a.long("ingredientId")
            ingredients.delete(ctx, id)
            buildJsonObject { put("deleted", id) }
        },

        // Shopping
        McpTool(
            "get_shopping_list", "Get the shopping list",
            "What's still to buy on a shopping list, in walking order for its shop, plus the household's other lists. " +
                "Items with checkIfNeeded are bulk stored ingredients a recipe wants: someone should look at home whether there's enough before buying them. " +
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
            val added = shopping.addItems(ctx, listId, inputs)
            buildJsonObject { put("added", JsonArray(added.map { renderItem(it) })) }
        },
        McpTool(
            "update_shopping_item", "Change a shopping item",
            "Change an item on a shopping list: its name, amount, note or priority, say it does need buying, or move it to another list.",
            schema(
                "itemId" to int("The item's id from get_shopping_list"),
                "name" to str("New name"),
                "amount" to num("New amount"),
                "unit" to str("Unit code for the amount, e.g. g, kg, ml, l, tbsp, can"),
                "note" to str("New note or variation (empty string clears it)"),
                "priority" to oneOf(PRIORITIES.toList(), "urgent, optional or normal"),
                "checkIfNeeded" to bool("false once someone has looked and the item does need buying"),
                "listId" to int("Move it to this list"),
                required = listOf("itemId"),
            ),
        ) { ctx, a ->
            val id = a.long("itemId")
            val noteGiven = a["note"] != null
            val patch = ShoppingItemPatch(
                name = a.optString("name"), amount = a.optDouble("amount"), unit = a.optString("unit"),
                note = if (noteGiven) (a.optString("note") ?: "") else null,
                priority = a.optString("priority"), checkIfNeeded = a.optBool("checkIfNeeded"), listId = a.optLong("listId"),
            )
            renderItem(shopping.updateItem(ctx, id, patch))
        },
        McpTool(
            "check_shopping_items", "Tick off shopping items",
            "Tick items off as bought, or untick them with checked=false. Each tick is recorded as a purchase, so don't use it just to tidy the list.",
            schema(
                "itemIds" to ids("Item ids from get_shopping_list"),
                "checked" to bool("true to tick off (default), false to put back on the list"),
                required = listOf("itemIds"),
            ),
        ) { ctx, a ->
            val ids = a.longs("itemIds")
            val check = a.optBool("checked") ?: true
            val items = shopping.setChecked(ctx, ids, check)
            buildJsonObject { put(if (check) "ticked" else "unticked", JsonArray(items.map { renderItem(it) })) }
        },
        McpTool(
            "get_purchases", "See what was bought",
            "What was ticked off the shopping lists, newest first, with the amount, shop and time of each. " +
                "Use it for questions like how often something is bought, or what was bought on a trip.",
            schema(
                "query" to str("Only things whose name contains this, e.g. \"milk\""),
                "days" to int("How far back to look (default 90)"),
                "limit" to int("Most purchases to return (default 200)"),
            ),
            readOnly = true,
        ) { ctx, a ->
            val found = shopping.purchases(ctx, a.optInt("days") ?: 90, a.optString("query"))
            buildJsonObject {
                put("count", found.size)
                put("purchases", JsonArray(found.take((a.optInt("limit") ?: 200).coerceIn(1, 1000)).map { renderPurchase(it) }))
            }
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
            val added = shopping.addRecipe(
                ctx, a.long("recipeId"), a.optInt("servings"), a.optBool("includeOptional") == true, a.optLong("listId"),
            )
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
            val meals = plan.meals(ctx, from, to)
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
            val m = plan.add(ctx, input)
            buildJsonObject { put("mealId", m.id); put("date", m.date); put("slot", m.slot); put("title", m.title) }
        },
        McpTool(
            "remove_planned_meal", "Remove a planned meal",
            "Take a meal off the plan.",
            schema("mealId" to int("The meal's id from get_meal_plan"), required = listOf("mealId")),
            destructive = true,
        ) { ctx, a ->
            val id = a.long("mealId")
            plan.delete(ctx, id)
            buildJsonObject { put("removed", id) }
        },

        // Freezer, fridge and cupboard
        McpTool(
            "list_storage", "What's in the freezer",
            "What's in the freezer, fridge and cupboard, with when each batch went in. Quantities without a unit are portions.",
            schema("location" to str("Only this place, e.g. \"freezer\" or the name of a second freezer")),
            readOnly = true,
        ) { ctx, a ->
            val locations = stock.locations(ctx)
            val items = stock.items(ctx)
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
            val locations = stock.locations(ctx)
            val where = a.optString("location") ?: "freezer"
            val locationId = findLocation(locations.map { it.id to (it.name to it.kind) }, where)
                ?: badRequest("There's nowhere called $where. Try one of: ${locations.joinToString { it.name }}")
            renderStock(stock.add(ctx, StockInput(
                locationId = locationId, name = a.optString("name"), recipeId = a.optLong("recipeId"),
                quantity = a.optDouble("quantity") ?: 1.0, unit = a.optString("unit"), note = a.optString("note"),
                addedAt = a.optString("addedOn"),
            )))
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
            val name = stock.get(ctx, id).name
            val left = stock.use(ctx, id, a.optDouble("quantity") ?: 1.0)
            buildJsonObject { put("name", name); put("left", left) }
        },
    )

    val byName = all.associateBy { it.name }

    private suspend fun searchRecipes(ctx: Ctx, query: String?, limit: Int): JsonElement {
        val found = recipes.search(ctx, query)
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
        val (lists, detail) = shopping.listWithOthers(ctx, listId)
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
            ).let { if (base == null) it else it.keepingLinks(base) }
        }

        fun parseIngredientLines(lines: List<String>): List<RecipeIngredientInput> {
            var section: String? = null
            return lines.mapNotNull { raw ->
                val line = raw.trim()
                if (line.length > IngredientLineParser.MAX_LINE) throw ToolArgumentError("An ingredient line can be up to ${IngredientLineParser.MAX_LINE} characters")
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

        /** A stored step with its ingredient links written out as scaled amounts. */
        fun stepText(text: String, lines: List<RecipeIngredientDto>, scale: Double): String =
            StepLinks.storedLink.replace(text) { m ->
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
                            i.madeFrom?.let {
                                put("canBeMadeFrom", buildJsonObject {
                                    put("recipeId", it.recipeId); put("name", it.name); put("servings", it.servings * scale)
                                })
                            }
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
            if (i.checkIfNeeded) put("checkIfNeeded", true)
            if (i.priority != "normal") put("priority", i.priority)
            if (i.tags.isNotEmpty()) put("tags", JsonArray(i.tags.map { JsonPrimitive(it) }))
            i.categoryName?.let { put("aisle", it) }
            i.recipeName?.let { put("forRecipe", it) }
            i.checkedAt?.let { put("tickedAt", it) }
        }

        fun renderPurchase(p: PurchaseDto) = buildJsonObject {
            put("text", amountText(p.amount, p.unit, p.name, null))
            p.note?.let { put("note", it) }
            put("boughtAt", p.boughtAt)
            p.shopName?.let { put("shop", it) }
            p.boughtBy?.let { put("boughtBy", it) }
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
