package app.lekker.backup

import app.lekker.recipes.StepLinks
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull

/** What a column that holds another row's id becomes when that row isn't in the backup. */
enum class Missing {
    /** Nothing. */
    EMPTY,

    /** The whole row goes, as it means nothing alone. */
    DROP_ROW,

    /** A new id that no row has, because it still says that there was one. */
    UNUSED_ID,
}

/** A column holding the id of a row in [table]. */
data class Ref(val table: String, val missing: Missing)

/**
 * One table of a household's data.
 *
 * @param refs every column that holds an id, apart from `id` and `household_id`. Restoring gives every row a new id, so
 *   one left out here would point at some other household's row. `BackupTest` checks that none is.
 * @param where which rows are the household's, `?` being its id.
 * @param fix changes ids written inside text or JSON. Null drops the row.
 */
class BackedUpTable(
    val name: String,
    val refs: Map<String, Ref> = emptyMap(),
    val where: String = "household_id = ?",
    val fix: (JsonObject, NewIds) -> JsonObject? = { row, _ -> row },
)

/** The id each restored row gets, by table and the id it had. */
interface NewIds {
    fun find(table: String, old: Long): Long?

    /** Like [find], or an id that no row has or will have. */
    fun findOrUnused(table: String, old: Long): Long
}

/** Whose rows are left as they are and who isn't in the household is nobody. */
const val USERS = "users"

private fun optional(table: String) = Ref(table, Missing.EMPTY)
private fun needed(table: String) = Ref(table, Missing.DROP_ROW)
private fun trace(table: String) = Ref(table, Missing.UNUSED_ID)
private fun ofRecipe() = "recipe_id IN (SELECT id FROM recipes WHERE household_id = ?)"

/** Everything in a backup, in an order where rows come after the ones they point at. */
val BACKED_UP: List<BackedUpTable> = listOf(
    BackedUpTable("photos", mapOf("uploaded_by" to optional(USERS))),
    BackedUpTable("categories"),
    BackedUpTable("ingredients", mapOf("category_id" to optional("categories"))),
    BackedUpTable("recipes", mapOf("created_by" to optional(USERS))),
    BackedUpTable("recipe_tags", mapOf("recipe_id" to needed("recipes")), ofRecipe()),
    BackedUpTable("recipe_photos", mapOf("recipe_id" to needed("recipes"), "photo_id" to needed("photos")), ofRecipe()),
    BackedUpTable("recipe_steps", mapOf("recipe_id" to needed("recipes"), "photo_id" to optional("photos")), ofRecipe()) { row, ids ->
        val text = row.text("text")?.let { t -> StepLinks.renumber(t) { ids.find("ingredients", it) } }
        row.with("text", JsonPrimitive(text))
    },
    BackedUpTable(
        "recipe_ingredients",
        mapOf("recipe_id" to needed("recipes"), "ingredient_id" to needed("ingredients"), "made_from_recipe_id" to optional("recipes")),
        ofRecipe(),
    ),
    BackedUpTable("shops"),
    BackedUpTable("shopping_lists", mapOf("shop_id" to optional("shops"))),
    BackedUpTable(
        "shopping_items",
        mapOf(
            "list_id" to needed("shopping_lists"),
            "ingredient_id" to optional("ingredients"),
            "category_id" to optional("categories"),
            "recipe_id" to optional("recipes"),
            "added_by" to optional(USERS),
            "checked_by" to optional(USERS),
        ),
    ),
    BackedUpTable(
        "shopping_item_tags",
        mapOf("item_id" to needed("shopping_items")),
        "item_id IN (SELECT id FROM shopping_items WHERE household_id = ?)",
    ),
    BackedUpTable("shop_checkoffs", mapOf("shop_id" to needed("shops"), "category_id" to optional("categories"))) { row, ids ->
        // See itemKey(): "i:12" is ingredient 12, "n:milk" is free text.
        val ingredient = row.text("item_key")?.takeIf { it.startsWith("i:") }?.drop(2)?.toLongOrNull()
        if (ingredient == null) row else row.with("item_key", JsonPrimitive("i:${ids.findOrUnused("ingredients", ingredient)}"))
    },
    BackedUpTable("item_memory", mapOf("category_id" to optional("categories"))),
    BackedUpTable("item_memory_variants"),
    BackedUpTable("storage_locations"),
    BackedUpTable(
        "stock_items",
        mapOf(
            "location_id" to needed("storage_locations"),
            "recipe_id" to optional("recipes"),
            "ingredient_id" to optional("ingredients"),
            "added_by" to optional(USERS),
        ),
    ),
    BackedUpTable("stock_events", mapOf("stock_item_id" to optional("stock_items"), "user_id" to optional(USERS))),
    BackedUpTable(
        "meal_plan",
        mapOf("recipe_id" to optional("recipes"), "stock_item_id" to trace("stock_items"), "created_by" to optional(USERS)),
    ),
    BackedUpTable(
        "meal_photos",
        mapOf("meal_id" to needed("meal_plan"), "photo_id" to needed("photos")),
        "meal_id IN (SELECT id FROM meal_plan WHERE household_id = ?)",
    ),
    // external_id is the other app's, so it stays. lekker_id is a recipe or a meal, whichever `kind` says.
    BackedUpTable("import_links", mapOf("external_id" to Ref(NOT_OURS, Missing.EMPTY), "lekker_id" to Ref(NOT_OURS, Missing.EMPTY))) { row, ids ->
        val table = if (row.text("kind") == "meals") "meal_plan" else "recipes"
        row.long("lekker_id")?.let { row.with("lekker_id", JsonPrimitive(ids.findOrUnused(table, it))) }
    },
    BackedUpTable(
        "purchases",
        mapOf(
            "item_id" to optional("shopping_items"),
            "ingredient_id" to optional("ingredients"),
            "shop_id" to optional("shops"),
            "bought_by" to optional(USERS),
        ),
    ),
    BackedUpTable("keep_times"),
    BackedUpTable(
        "shopping_item_events",
        mapOf("item_id" to trace("shopping_items"), "ingredient_id" to optional("ingredients"), "user_id" to optional(USERS)),
    ) { row, ids -> row.with("details", eventDetails(row["details"], ids)) },
    BackedUpTable("loyalty_cards", mapOf("shop_id" to optional("shops"))),
)

/** For a column that [BackedUpTable.fix] sees to, or that never held one of our ids. */
const val NOT_OURS = ""

/** Tables that a backup leaves out, and why. */
val LEFT_OUT: Map<String, String> = mapOf(
    "households" to "one row, kept in the backup's own details",
    "users" to "accounts belong to people, not to the household",
    "sessions" to "sign-ins",
    "household_members" to "whoever restores a backup owns the new household, and invites the others",
    "household_invites" to "a way in",
    "household_invite_uses" to "goes with the invites",
    "api_tokens" to "a way in",
    "recipe_shares" to "a public link opens one recipe, and it still opens the original",
    "applied_changes" to "only matters for minutes",
    "import_runs" to "reports of past imports, full of old ids",
    "household_backups" to "backups themselves",
)

/** Ids inside what `ItemEventDetails` keeps: the item as it was when it was removed, and the event this one undid. */
private fun eventDetails(details: JsonElement?, ids: NewIds): JsonElement {
    if (details !is JsonObject) return JsonObject(emptyMap())
    val changed = details.toMutableMap()
    (details["item"] as? JsonObject)?.let { item ->
        var new = item
        for ((key, table) in listOf("id" to "shopping_items", "listId" to "shopping_lists")) {
            item.long(key)?.let { new = new.with(key, JsonPrimitive(ids.findOrUnused(table, it))) }
        }
        for ((key, table) in listOf("ingredientId" to "ingredients", "categoryId" to "categories", "recipeId" to "recipes")) {
            item.long(key)?.let { new = new.with(key, JsonPrimitive(ids.find(table, it))) }
        }
        changed["item"] = new
    }
    (details["undoes"] as? JsonObject)?.let { undone ->
        undone.long("id")?.let { changed["undoes"] = undone.with("id", JsonPrimitive(ids.findOrUnused("shopping_item_events", it))) }
    }
    return JsonObject(changed)
}

/** The row as it goes into the new household, or null when it can't be without a row that isn't there. */
fun BackedUpTable.renumber(row: JsonObject, householdId: Long, ids: NewIds): JsonObject? {
    val new = row.toMutableMap()
    if ("id" in row) new["id"] = JsonPrimitive(row.long("id")?.let { ids.find(name, it) } ?: return null)
    if ("household_id" in row) new["household_id"] = JsonPrimitive(householdId)
    for ((column, ref) in refs) {
        if (ref.table == NOT_OURS || column !in row) continue
        val old = row.long(column)
        val id = if (old == null) null else if (ref.missing == Missing.UNUSED_ID) ids.findOrUnused(ref.table, old) else ids.find(ref.table, old)
        if (id == null && ref.missing == Missing.DROP_ROW) return null
        new[column] = JsonPrimitive(id)
    }
    return fix(JsonObject(new), ids)
}

fun JsonObject.long(key: String): Long? = (this[key] as? JsonPrimitive)?.longOrNull
fun JsonObject.text(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.contentOrNull
fun JsonObject.with(key: String, value: JsonElement) = JsonObject(this + (key to value))
