package app.lekker.plan

import app.lekker.recipes.MadeFrom
import app.lekker.stock.useStock
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import org.jetbrains.exposed.v1.javatime.date

val SLOTS = listOf("breakfast", "lunch", "dinner", "snack")

@Serializable
data class MealDto(
    val id: Long,
    val date: String,
    val slot: String,
    val title: String,
    val recipeId: Long? = null,
    val stockItemId: Long? = null,
    /** True when the planned freezer batch has since been used up or thrown out. */
    val stockGone: Boolean = false,
    val coverPhotoId: Long? = null,
    val servings: Int? = null,
    val note: String? = null,
    val done: Boolean = false,
    /** How it went, once eaten. */
    val comment: String? = null,
    val photoIds: List<Long> = emptyList(),
    /** What was put away after cooking it: portions, or an amount in [leftoversUnit]. */
    val leftovers: Double? = null,
    val leftoversUnit: String? = null,
    /** The menu this is a dish of. Its dishes share a day and slot. */
    val menu: PlannedMenu? = null,
)

/** A menu on the plan. [id] is this time it was planned, [menuId] the saved menu while it exists. */
@Serializable
data class PlannedMenu(val id: Long, val menuId: Long? = null, val name: String, val people: Int)

/** Changes a whole menu on the plan. Another number of people scales every dish. */
@Serializable
data class PlannedMenuPatch(val date: String? = null, val slot: String? = null, val people: Int? = null)

/** When a saved menu was last eaten and when it's next planned. */
@Serializable
data class MenuDays(val menuId: Long, val lastEaten: String? = null, val next: String? = null)

@Serializable
data class MealInput(
    val date: String,
    val slot: String = "dinner",
    val title: String? = null,
    val recipeId: Long? = null,
    val stockItemId: Long? = null,
    val servings: Int? = null,
    val note: String? = null,
    /** Already eaten, e.g. a meal cooked without planning it. */
    val done: Boolean = false,
)

@Serializable
data class MealPatch(
    val date: String? = null,
    val slot: String? = null,
    val title: String? = null,
    val servings: Int? = null,
    val note: String? = null,
    val comment: String? = null,
    /** Replaces the meal's photos. */
    val photoIds: List<Long>? = null,
)

/**
 * Moves a meal to another day. With [swap], the meals already in that day's slot go to the
 * day the meal came from; without it they stay and the day has both.
 */
@Serializable
data class MoveRequest(val date: String, val swap: Boolean = false)

/** When a recipe was last eaten. */
@Serializable
data class LastEaten(val recipeId: Long, val date: String)

@Serializable
data class DoneRequest(val done: Boolean = true, val useStock: Boolean = true)

@Serializable
data class PlannedIngredient(
    val ingredientId: Long,
    val name: String,
    val amount: Double? = null,
    val unit: String? = null,
    val categoryName: String? = null,
    val recipes: List<String>,
    val recipeIds: List<Long>,
    /** The household has some of this in the fridge, freezer or cupboard. */
    val inStock: Boolean = false,
    val optional: Boolean = false,
    /** The household's own recipe for it, to make it instead of buying it. */
    val madeFrom: MadeFrom? = null,
    /** It's being made, so what [madeFrom] needs is in the list too and this isn't something to buy. */
    val making: Boolean = false,
    /** The planned meals it's for, also when it's for something made for them. */
    val mealIds: List<Long> = emptyList(),
)

/** How much cooking a night has room for. */
@Serializable
enum class NightKind {
    /** Time for a big cook. */
    @SerialName("free") FREE,
    @SerialName("normal") NORMAL,
    /** Half an hour or so, or something from the freezer. */
    @SerialName("quick") QUICK,
    @SerialName("visitors") VISITORS,
    /** Eating elsewhere: nothing is suggested. */
    @SerialName("out") OUT,
}

@Serializable
enum class SuggestionReason {
    @SerialName("regular") REGULAR,
    @SerialName("favourite") FAVOURITE,
    @SerialName("freezer") FREEZER,
    /** Never eaten before. Only used when nothing else fits. */
    @SerialName("new") NEW,
}

@Serializable
data class SuggestNight(val date: String, val kind: NightKind = NightKind.NORMAL)

/** A suggestion that's staying, so the others go with it. */
@Serializable
data class KeptSuggestion(val date: String, val recipeId: Long? = null, val stockItemId: Long? = null)

@Serializable
data class SuggestRequest(
    /** The nights to fill. Ones that already have a dinner are skipped. */
    val nights: List<SuggestNight>,
    val keep: List<KeptSuggestion> = emptyList(),
    /** Recipes and freezer batches that were turned down. */
    val avoidRecipes: Set<Long> = emptySet(),
    val avoidStock: Set<Long> = emptySet(),
    /** Old favourites to bring back in seven nights. */
    val favourites: Int = 1,
    /** Portions a dinner from the freezer uses. */
    val portions: Int = 2,
    /** Whether dinners can come from the freezer. */
    val freezer: Boolean = true,
    /** Another number gives other suggestions. */
    val seed: Int = 0,
)

/** A dinner that could go on a night. Nothing is planned until it's sent to `/api/meal-plan/bulk`. */
@Serializable
data class SuggestedMeal(
    val date: String,
    val title: String,
    val reason: SuggestionReason,
    val recipeId: Long? = null,
    val stockItemId: Long? = null,
    val coverPhotoId: Long? = null,
    /** The recipe's servings, or the portions to take out of the freezer. */
    val servings: Int,
    val totalMinutes: Int? = null,
    /** Goes in a slow cooker, so someone has to start it earlier in the day. */
    val slowCooked: Boolean = false,
    val lastEaten: String? = null,
    val timesEaten: Int = 0,
    /** When the freezer batch was put away. */
    val frozenOn: String? = null,
)

@Serializable
data class MealsInput(val meals: List<MealInput>)
