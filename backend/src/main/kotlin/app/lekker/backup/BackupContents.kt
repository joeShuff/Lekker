package app.lekker.backup

import app.lekker.recipes.StepLinks
import kotlinx.serialization.json.JsonArray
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
    BackedUpTable("rebuy_choices"),
    BackedUpTable(
        "shopping_item_events",
        mapOf("item_id" to trace("shopping_items"), "ingredient_id" to optional("ingredients"), "user_id" to optional(USERS)),
    ) { row, ids -> row.with("details", itemDetails(row["details"], ids)) },
    BackedUpTable(
        "meal_events",
        mapOf(
            "meal_id" to trace("meal_plan"),
            "recipe_id" to optional("recipes"),
            "user_id" to optional(USERS),
            "swap_event_id" to needed("meal_events"),
        ),
    ) { row, ids -> row.with("details", mealDetails(row["details"], ids)) },
    BackedUpTable("household_events", mapOf("user_id" to optional(USERS))),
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
private fun itemDetails(details: JsonElement?, ids: NewIds): JsonElement = details.changing(
    "item" to { it.renumbered(ids, always = mapOf("id" to "shopping_items", "listId" to "shopping_lists"), ifThere = mapOf("ingredientId" to "ingredients", "categoryId" to "categories", "recipeId" to "recipes")) },
    "undoes" to { it.renumbered(ids, always = mapOf("id" to "shopping_item_events")) },
)

/** Ids inside what `MealEventDetails` keeps: a removed meal, a batch that was eaten, the event this one undid and changed photos. */
private fun mealDetails(details: JsonElement?, ids: NewIds): JsonElement = details.changing(
    "meal" to { meal ->
        meal.renumbered(ids, always = mapOf("id" to "meal_plan", "stockItemId" to "stock_items"), ifThere = mapOf("recipeId" to "recipes", "coverPhotoId" to "photos"))
            .withPhotos("photoIds", ids)
    },
    "used" to { used ->
        used.changing(
            "batch" to {
                it.renumbered(ids, always = mapOf("id" to "stock_items", "locationId" to "storage_locations"), ifThere = mapOf("recipeId" to "recipes", "recipeCoverPhotoId" to "photos", "ingredientId" to "ingredients"))
            },
        )
    },
    "undoes" to { it.renumbered(ids, always = mapOf("id" to "meal_events")) },
).let { new ->
    val changes = (new["changes"] as? JsonArray)?.map { change ->
        // Photos are written as "12,13".
        if (change !is JsonObject || change.text("field") != "photos") change
        else JsonObject(change.mapValues { (key, value) -> if (key == "from" || key == "to") newPhotoList(value, ids) else value })
    }
    if (changes == null) new else new.with("changes", JsonArray(changes))
}

private fun newPhotoList(list: JsonElement, ids: NewIds): JsonPrimitive = JsonPrimitive(
    (list as? JsonPrimitive)?.contentOrNull?.split(',')?.mapNotNull { id -> id.toLongOrNull()?.let { ids.find("photos", it) } }?.joinToString(",")?.ifEmpty { null },
)

/** Changes the parts of an object that are there and are objects themselves. */
private fun JsonElement?.changing(vararg parts: Pair<String, (JsonObject) -> JsonObject>): JsonObject {
    var new = this as? JsonObject ?: return JsonObject(emptyMap())
    for ((key, change) in parts) (new[key] as? JsonObject)?.let { new = new.with(key, change(it)) }
    return new
}

/** New ids for these keys, by table. When the row isn't in the backup, [always] still gets an id, which no row has, and [ifThere] gets none. */
private fun JsonObject.renumbered(ids: NewIds, always: Map<String, String>, ifThere: Map<String, String> = emptyMap()): JsonObject = JsonObject(
    mapValues { (key, value) ->
        when (key) {
            in always -> JsonPrimitive(long(key)?.let { ids.findOrUnused(always.getValue(key), it) })
            in ifThere -> JsonPrimitive(long(key)?.let { ids.find(ifThere.getValue(key), it) })
            else -> value
        }
    },
)

private fun JsonObject.withPhotos(key: String, ids: NewIds): JsonObject {
    val old = this[key] as? JsonArray ?: return this
    return with(key, JsonArray(old.mapNotNull { id -> (id as? JsonPrimitive)?.longOrNull?.let { ids.find("photos", it) }?.let(::JsonPrimitive) }))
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
        if (old != null && id == null && ref.missing == Missing.DROP_ROW) return null
        new[column] = JsonPrimitive(id)
    }
    return fix(JsonObject(new), ids)
}

fun JsonObject.long(key: String): Long? = (this[key] as? JsonPrimitive)?.longOrNull
fun JsonObject.text(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.contentOrNull
fun JsonObject.with(key: String, value: JsonElement) = JsonObject(this + (key to value))
