package app.lekker.plan

import app.lekker.recipes.MadeFrom
import app.lekker.shopping.ItemChange
import app.lekker.shopping.UndoneEvent
import app.lekker.stock.StockItemDto
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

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
)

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
data class SuggestNight(
    val date: String,
    val kind: NightKind = NightKind.NORMAL,
    /** Only recipes with all of these tags are suggested. */
    val tags: List<String> = emptyList(),
)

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

/** Something that happened to a planned meal. */
@Serializable
data class MealEventDto(
    val id: Long,
    val mealId: Long,
    /** added, changed (moving it is a change of date), eaten, uneaten or removed. */
    val kind: String,
    /** Null when they've left. */
    val by: String? = null,
    val at: String,
    /** What the meal was called at the time. */
    val title: String,
    val details: MealEventDetails = MealEventDetails(),
    /** Whether it can still be undone. Only filled in for the history of the whole plan. */
    val canUndo: Boolean = false,
)

/** What's known about a [MealEventDto]. Stored as it is here, so fields can be added but not renamed or removed. */
@Serializable
data class MealEventDetails(
    /** The API key it came through, e.g. "Home Assistant". */
    val via: String? = null,
    /** The day and slot it was planned for or taken off. Not known for meals planned before this was recorded. */
    val date: String? = null,
    val slot: String? = null,
    val servings: Int? = null,
    /** It was already eaten when it was added. */
    val done: Boolean = false,
    /** The fields are date, slot, title, servings, note, comment and photos (ids, separated by commas). */
    val changes: List<ItemChange> = emptyList(),
    /** The meals that went the other way when it was moved. */
    val swappedWith: List<String> = emptyList(),
    /** What eating it took out of the freezer. */
    val used: UsedBatch? = null,
    /** A removed meal as it was, so it can be put back. */
    val meal: MealDto? = null,
    /** The earlier event this one was the undo of. */
    val undoes: UndoneEvent? = null,
)

/** Some of a batch that was eaten: [quantity] of [batch], as it was before. */
@Serializable
data class UsedBatch(val batch: StockItemDto, val quantity: Double)
