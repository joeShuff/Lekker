package app.lekker.usesoon

import kotlinx.serialization.Serializable

/** Where a [UseSoonItem] comes from, and what its id is of: a purchase or a batch in the fridge. */
val USE_SOON_SOURCES = setOf("shopping", "stock")

@Serializable
data class UseSoonMeal(val id: Long, val title: String, val date: String)

@Serializable
data class UseSoonItem(
    /** "shopping" or "stock". */
    val source: String,
    val id: Long,
    val name: String,
    val ingredientId: Long? = null,
    /** Cooked from this recipe, so it's leftovers. */
    val recipeId: Long? = null,
    /** The day it was bought or put in the fridge. */
    val since: String,
    val shopName: String? = null,
    /** How long it's thought to keep, and the name that's remembered under: its own, or "Leftovers". */
    val keepDays: Int,
    val keepName: String,
    /** The last day it's probably good. In the past means check it. */
    val bestBy: String,
    /** The next planned meal that uses it. */
    val meal: UseSoonMeal? = null,
    /** That meal is in time, so there's nothing to do. */
    val covered: Boolean = false,
    /** How much of a batch in the fridge is left. */
    val quantity: Double? = null,
    val unit: String? = null,
)

@Serializable
data class UseSoonList(
    /** Soonest first. */
    val items: List<UseSoonItem>,
    /** Names the household never wants to see here. */
    val hidden: List<String>,
)

@Serializable
data class SnoozeRequest(val days: Int = 2)

/** Changes how long something keeps, or whether it's shown. What's left out stays as it was. */
@Serializable
data class KeepInput(val name: String, val days: Int? = null, val hidden: Boolean? = null)
