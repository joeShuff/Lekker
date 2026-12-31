package app.lekker.rebuy

import kotlinx.serialization.Serializable

/** Something the household buys regularly that's about due again. */
@Serializable
data class RebuyItem(
    /** As it was called last time it was bought. */
    val name: String,
    val ingredientId: Long? = null,
    /** How much is always bought, when it's the same each time. */
    val amount: Double? = null,
    val unit: String? = null,
    /** The usual number of days between buying it. */
    val everyDays: Int,
    /** The day it was last bought, and how many days ago that is. */
    val lastBought: String,
    val daysSince: Int,
    /** How long "not yet" should put it off for. */
    val snoozeDays: Int,
)

@Serializable
data class RebuyList(
    /** Most overdue first, for how often each is bought. */
    val items: List<RebuyItem>,
    /** Names the household never wants suggested. */
    val hidden: List<String>,
)

@Serializable
data class RebuySnooze(val name: String, val days: Int)

@Serializable
data class RebuyHidden(val name: String, val hidden: Boolean)
