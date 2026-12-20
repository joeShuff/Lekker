package app.lekker.plan

import app.lekker.stock.useStock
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
)

/** One meal of one day, for Home Assistant and other dashboards. Everything but date and slot is null when nothing is planned. */
@Serializable
data class DayMeal(
    val date: String,
    val slot: String,
    val title: String? = null,
    val mealId: Long? = null,
    val recipeId: Long? = null,
    /** A photo link that works without signing in. */
    val imageUrl: String? = null,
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
)
