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
)

@Serializable
data class MealPatch(
    val date: String? = null,
    val slot: String? = null,
    val title: String? = null,
    val servings: Int? = null,
    val note: String? = null,
)

/**
 * Moves a meal to another day. With [swap], the meals already in that day's slot go to the
 * day the meal came from; without it they stay and the day has both.
 */
@Serializable
data class MoveRequest(val date: String, val swap: Boolean = false)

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
