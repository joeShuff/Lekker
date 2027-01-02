package app.lekker.plan

import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * Suggests a week of dinners from what the household has eaten before. Plain scoring rules: no
 * database, no clock and no AI, so the same input always gives the same week.
 */
class WeekPlanner(
    private val dishes: List<Dish>,
    /** Meals already eaten or planned around the nights to fill. */
    private val fixed: List<FixedMeal> = emptyList(),
    /** Suggestions for other nights that are staying. */
    private val kept: List<FixedMeal> = emptyList(),
    private val batches: List<Batch> = emptyList(),
    /** How many old favourites to bring back in seven nights. */
    private val favouritesPerWeek: Int = 1,
    /** Changes the suggestions while following the same rules. 0 gives the best scoring week. */
    seed: Int = 0,
) {
    data class Dish(
        val recipeId: Long,
        val name: String,
        val tags: List<String> = emptyList(),
        val prepMinutes: Int? = null,
        val cookMinutes: Int? = null,
        /** The days it was eaten before today, oldest first. */
        val eaten: List<LocalDate> = emptyList(),
    )

    data class FixedMeal(val date: LocalDate, val title: String, val recipeId: Long? = null, val tags: List<String> = emptyList())

    /** Cooked portions waiting in the freezer, enough for a dinner. */
    data class Batch(val stockItemId: Long, val name: String, val recipeId: Long?, val tags: List<String>, val dinners: Int, val addedOn: LocalDate)

    /** Only dishes with all of [tags] fit it. */
    data class Night(val date: LocalDate, val kind: NightKind, val tags: Set<String> = emptySet())

    data class Pick(val night: Night, val dish: Dish? = null, val batch: Batch? = null, val reason: SuggestionReason)

    private class Option(
        val dish: Dish?,
        val batch: Batch?,
        val reason: SuggestionReason,
        val recipeId: Long?,
        val traits: Traits,
        /** What it's worth on each night, or null where it doesn't fit. */
        val worth: Map<LocalDate, Double?>,
    )

    private class Placed(val date: LocalDate, val recipeId: Long?, val traits: Traits, val option: Option?)

    private val random = if (seed == 0) null else Random(seed)

    fun plan(nights: List<Night>): List<Pick> {
        val open = nights.sortedBy { it.date }
        if (open.isEmpty()) return emptyList()
        val wanted = (favouritesPerWeek * (open.size + kept.size) / 7.0).roundToInt().coerceAtLeast(if (favouritesPerWeek > 0) 1 else 0)
        val first = (open.map { it.date } + kept.map { it.date }).min()
        val oldFavourites = dishes.filter { isOldFavourite(it, first) }.map { it.recipeId }.toSet()
        val target = (wanted - kept.count { it.recipeId in oldFavourites }).coerceAtLeast(0)
        val options = dishOptions(open, oldFavourites) + batchOptions(open)
        val fixedPlaced = (fixed + kept).map { Placed(it.date, it.recipeId, Traits.of(it.title, it.tags), null) }

        val chosen = arrayOfNulls<Option>(open.size)
        fun total(): Double {
            val placed = open.mapIndexedNotNull { i, n -> chosen[i]?.let { Placed(n.date, it.recipeId, it.traits, it) } }
            var sum = placed.sumOf { it.option!!.worth.getValue(it.date)!! }
            for ((i, a) in placed.withIndex()) {
                for (j in i + 1 until placed.size) sum -= clash(a, placed[j])
                for (f in fixedPlaced) sum -= clash(a, f)
            }
            sum += open.indices.count { chosen[it] != null && open[it].tags.isNotEmpty() } * ASKED_FOR
            val favourites = placed.count { it.option!!.reason == SuggestionReason.FAVOURITE }
            sum += if (favourites <= target) favourites * FAVOURITE_BONUS else target * FAVOURITE_BONUS - (favourites - target) * TOO_MANY
            for ((batch, uses) in placed.mapNotNull { it.option!!.batch }.groupingBy { it }.eachCount()) {
                if (uses > batch.dinners) sum -= (uses - batch.dinners) * REPEAT
            }
            return sum
        }

        // Nights with tags choose first, the ones with the least choice before the others, so that no other night takes
        // the only dish that fits one of them.
        val order = open.indices.sortedBy { i ->
            if (open[i].tags.isEmpty()) Int.MAX_VALUE else options.count { it.worth[open[i].date] != null }
        }

        // Improve one night, or swap two nights, until nothing makes the week better.
        var best = 0.0
        var improved = true
        fun keepIfBetter(change: () -> Unit, undo: () -> Unit) {
            change()
            val now = total()
            if (now > best + 1e-9) { best = now; improved = true } else undo()
        }
        while (improved) {
            improved = false
            for (i in order) {
                for (option in options) {
                    if (option.worth[open[i].date] == null || chosen[i] === option) continue
                    val before = chosen[i]
                    keepIfBetter({ chosen[i] = option }, { chosen[i] = before })
                }
                for (j in 0 until i) {
                    val a = chosen[i]
                    val b = chosen[j]
                    if (a != null && a.worth[open[j].date] == null || b != null && b.worth[open[i].date] == null) continue
                    keepIfBetter({ chosen[i] = b; chosen[j] = a }, { chosen[i] = a; chosen[j] = b })
                }
            }
        }
        return open.mapIndexedNotNull { i, n -> chosen[i]?.let { Pick(n, it.dish, it.batch, it.reason) } }
    }

    private fun dishOptions(nights: List<Night>, oldFavourites: Set<Long>) = dishes.map { dish ->
        val reason = when {
            dish.recipeId in oldFavourites -> SuggestionReason.FAVOURITE
            dish.eaten.isEmpty() -> SuggestionReason.NEW
            else -> SuggestionReason.REGULAR
        }
        val traits = Traits.of(dish.name, dish.tags)
        val wobble = wobble()
        Option(dish, null, reason, dish.recipeId, traits, nights.associate { n ->
            val liking = when (reason) {
                SuggestionReason.FAVOURITE -> dish.eaten.size * 0.35
                SuggestionReason.NEW -> NEVER_EATEN
                else -> habit(dish.eaten, n.date)
            }
            n.date to fit(dish, n.kind)?.takeIf { dish.tags.containsAll(n.tags) }?.let { sqrt(liking) * it * wobble }
        })
    }

    /** Freezer meals are for quick nights, oldest batch first. */
    private fun batchOptions(nights: List<Night>) = batches.sortedBy { it.addedOn }.mapIndexed { i, b ->
        val wobble = wobble()
        Option(null, b, SuggestionReason.FREEZER, b.recipeId, Traits.of(b.name, b.tags), nights.associate { n ->
            n.date to if (n.kind == NightKind.QUICK && b.tags.containsAll(n.tags)) (FROM_FREEZER - 0.05 * i).coerceAtLeast(0.5) * wobble else null
        })
    }

    private fun wobble() = random?.let { 0.7 + 0.6 * it.nextDouble() } ?: 1.0

    companion object {
        private const val HALF_LIFE_DAYS = 60.0
        private const val NEVER_EATEN = 0.01
        private const val FROM_FREEZER = 2.0
        private const val FAVOURITE_BONUS = 1.0
        private const val TOO_MANY = 3.0
        /** More than any meal is worth, so a night is left empty rather than repeat one. */
        private const val REPEAT = 20.0
        private const val SAME_KIND = 1.5
        /** More than SAME_KIND can take off, so pasta asked for two nights running is given, but less than REPEAT. */
        private const val ASKED_FOR = 10.0
        const val REPEAT_NIGHTS = 7L

        /** Every time it was eaten counts, and older times count for less. */
        fun habit(eaten: List<LocalDate>, on: LocalDate) = eaten.sumOf { 0.5.pow(ChronoUnit.DAYS.between(it, on) / HALF_LIFE_DAYS) }

        /** Eaten at least 3 times, but not for 90 days and at least twice as long as usual. */
        fun isOldFavourite(dish: Dish, on: LocalDate): Boolean {
            if (dish.eaten.size < 3) return false
            val gaps = dish.eaten.zipWithNext { a, b -> ChronoUnit.DAYS.between(a, b) }.sorted()
            return ChronoUnit.DAYS.between(dish.eaten.last(), on) >= maxOf(90L, 2 * gaps[gaps.size / 2])
        }

        fun isSlowCooked(dish: Dish) = (dish.tags + dish.name.lowercase()).any { "slow cooker" in it || "slowcooker" in it || "slow-cooker" in it }

        /** Time at the stove that evening: a slow cooker only needs its prep. Null when the recipe has no times. */
        fun effortMinutes(dish: Dish): Int? = when {
            isSlowCooked(dish) -> dish.prepMinutes
            dish.prepMinutes == null && dish.cookMinutes == null -> null
            else -> (dish.prepMinutes ?: 0) + (dish.cookMinutes ?: 0)
        }

        /** How well a dish suits a kind of night, or null when it doesn't. */
        fun fit(dish: Dish, kind: NightKind): Double? {
            val effort = effortMinutes(dish)
            val total = (dish.prepMinutes ?: 0) + (dish.cookMinutes ?: 0)
            return when (kind) {
                NightKind.QUICK -> when {
                    effort == null || effort > 40 -> null
                    effort > 30 || isSlowCooked(dish) -> 0.7
                    else -> 1.0
                }
                NightKind.NORMAL, NightKind.VISITORS -> if ((effort ?: 45) <= 60) 1.0 else 0.3
                NightKind.FREE -> if (total >= 60) 1.3 else 0.5
                NightKind.OUT -> null
            }
        }

        private fun clash(a: Placed, b: Placed): Double {
            val apart = abs(ChronoUnit.DAYS.between(a.date, b.date))
            if (apart < REPEAT_NIGHTS && (a.recipeId != null && a.recipeId == b.recipeId || a.traits.dish != null && a.traits.dish == b.traits.dish)) return REPEAT
            return if (apart <= 1 && a.traits.kinds.any { it in b.traits.kinds }) SAME_KIND else 0.0
        }
    }

    /** What sort of meal it is, worked out from its name and tags. */
    class Traits(
        /** Meals such as bolognese that a household has several recipes for, but wouldn't eat twice in a week. */
        val dish: String?,
        val kinds: Set<String>,
    ) {
        companion object {
            private val DISHES = listOf("bolognese", "stew", "chilli con carne", "vegetarian chilli", "korma", "ratatouille", "risotto", "lasagne", "falafel", "quiche", "shepherd's pie")
            private val KINDS = mapOf(
                "pasta" to listOf("pasta", "spaghetti", "bolognese", "lasagne", "macaroni", "mac and cheese", "carbonara", "orzo", "ragu"),
                "noodles" to listOf("noodles", "chow mein"),
                "curry" to listOf("curry", "korma", "dahl", "dhal"),
                "soup" to listOf("soup"),
                "stew" to listOf("stew", "casserole", "chilli con carne", "vegetarian chilli"),
                "pie" to listOf("pie", "quiche", "spanakopita"),
                "potato" to listOf("potato", "potatoes", "mash", "hutspot"),
                "wrap" to listOf("wrap", "wraps", "burrito", "burritos", "gyros", "quesadillas", "enchilada"),
                "burger" to listOf("burger", "burgers"),
                "pizza" to listOf("pizza"),
                "rice" to listOf("rice", "risotto"),
            )

            fun of(name: String, tags: List<String>): Traits {
                val title = words(name)
                val all = tags.map(::words) + title
                return Traits(DISHES.firstOrNull { words(it) in title }, KINDS.filterValues { ws -> ws.any { w -> all.any { words(w) in it } } }.keys)
            }

            /** Lower case with a space round every word, so "pie" doesn't match "piece". */
            private fun words(s: String) = " " + s.lowercase().replace(Regex("[^\\p{L}\\p{N}']+"), " ").trim() + " "
        }
    }
}
