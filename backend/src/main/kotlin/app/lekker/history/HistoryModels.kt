package app.lekker.history

import app.lekker.plan.MealEventDto
import app.lekker.shopping.ItemChange
import app.lekker.shopping.ItemEventDto
import app.lekker.stock.StockEventDto
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class HistoryArea {
    @SerialName("plan") PLAN,
    @SerialName("shopping") SHOPPING,
    @SerialName("freezer") FREEZER,
    @SerialName("recipes") RECIPES,
    @SerialName("household") HOUSEHOLD,
}

/** One thing that happened in the household. Exactly one of [meal], [item], [stock] and [event] says what. */
@Serializable
data class HistoryEntry(
    val area: HistoryArea,
    val at: String,
    val meal: MealEventDto? = null,
    val item: ItemEventDto? = null,
    val stock: StockEventDto? = null,
    val event: HouseholdEventDto? = null,
)

/** What a [HouseholdEventDto] can be, and which part of the household it's about. */
enum class HouseholdEventKind(val code: String, val area: HistoryArea) {
    RECIPE_ADDED("recipe_added", HistoryArea.RECIPES),
    RECIPE_CHANGED("recipe_changed", HistoryArea.RECIPES),
    RECIPE_REMOVED("recipe_removed", HistoryArea.RECIPES),
    RECIPE_SHARED("recipe_shared", HistoryArea.RECIPES),
    RECIPE_UNSHARED("recipe_unshared", HistoryArea.RECIPES),
    LIST_ADDED("list_added", HistoryArea.SHOPPING),
    LIST_RENAMED("list_renamed", HistoryArea.SHOPPING),
    LIST_REMOVED("list_removed", HistoryArea.SHOPPING),
    LIST_CLEARED("list_cleared", HistoryArea.SHOPPING),
    MEMBER_JOINED("member_joined", HistoryArea.HOUSEHOLD),
    MEMBER_LEFT("member_left", HistoryArea.HOUSEHOLD),
    MEMBER_REMOVED("member_removed", HistoryArea.HOUSEHOLD),
    SETTINGS_CHANGED("settings_changed", HistoryArea.HOUSEHOLD),
    IMPORTED("imported", HistoryArea.HOUSEHOLD),
}

@Serializable
data class HouseholdEventDto(
    val id: Long,
    /** One of [HouseholdEventKind]'s codes. */
    val kind: String,
    /** The recipe, list or person, called what it was then; the household for settings and the source for an import. */
    val name: String,
    /** Null when they've left. */
    val by: String? = null,
    val at: String,
    val details: HouseholdEventDetails = HouseholdEventDetails(),
)

/** Stored as it is here, so fields can be added but not renamed or removed. */
@Serializable
data class HouseholdEventDetails(
    /** The API key it came through, e.g. "Home Assistant". */
    val via: String? = null,
    /** Settings: name, units, ovenScale, plan, shopping, freezer, backups or backupsKept. A renamed list or recipe: name. */
    val changes: List<ItemChange> = emptyList(),
    /** The parts of a recipe that were edited, e.g. ingredients. */
    val parts: List<String> = emptyList(),
    /** How many items went with a list, or were cleared from it. */
    val items: Int? = null,
    /** How many of each kind an import saved: recipes, meals, items and purchases. */
    val imported: Map<String, Int> = emptyMap(),
)
