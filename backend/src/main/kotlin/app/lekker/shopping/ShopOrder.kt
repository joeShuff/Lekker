package app.lekker.shopping

import java.time.Duration
import java.time.Instant

data class Checkoff(val key: String, val categoryId: Long?, val at: Instant)

/**
 * The order things get ticked off in a shop, learned from past trips.
 * Scores run from 0 (first thing you pick up) to 1 (last).
 */
data class ShopOrder(val itemScores: Map<String, Double>, val categoryScores: Map<Long, Double>, val trips: Int) {
    val learned get() = trips >= MIN_TRIPS

    companion object {
        const val MIN_TRIPS = 2
        val EMPTY = ShopOrder(emptyMap(), emptyMap(), 0)
    }
}

object ShopOrderLearner {
    /** Ticks further apart than this are separate trips. */
    val TRIP_GAP: Duration = Duration.ofMinutes(90)

    /** Trips with fewer items than this are probably ticked off at home, so they don't count. */
    const val MIN_ITEMS_PER_TRIP = 3

    /** Each older trip counts this much less than the one after it, so a changed layout is picked up quickly. */
    const val DECAY = 0.85

    /**
     * Learns from the trips that are over [at] this time. The one under way waits until it's done:
     * otherwise every tick would change the order, and the list would move while it's being used.
     */
    fun learn(checkoffs: List<Checkoff>, at: Instant): ShopOrder {
        val trips = splitTrips(checkoffs.sortedBy { it.at })
            .filter { trip -> Duration.between(trip.last().at, at) > TRIP_GAP }
            .map { trip -> trip.distinctBy { it.key } }
            .filter { it.size >= MIN_ITEMS_PER_TRIP }
        if (trips.isEmpty()) return ShopOrder.EMPTY

        val itemSum = HashMap<String, Double>()
        val itemWeight = HashMap<String, Double>()
        val catSum = HashMap<Long, Double>()
        val catWeight = HashMap<Long, Double>()
        trips.asReversed().forEachIndexed { age, trip ->
            val w = Math.pow(DECAY, age.toDouble())
            trip.forEachIndexed { i, c ->
                val pos = i.toDouble() / (trip.size - 1)
                itemSum.merge(c.key, w * pos, Double::plus)
                itemWeight.merge(c.key, w, Double::plus)
                c.categoryId?.let { cat ->
                    catSum.merge(cat, w * pos, Double::plus)
                    catWeight.merge(cat, w, Double::plus)
                }
            }
        }
        return ShopOrder(
            itemScores = itemSum.mapValues { (k, v) -> v / itemWeight.getValue(k) },
            categoryScores = catSum.mapValues { (k, v) -> v / catWeight.getValue(k) },
            trips = trips.size,
        )
    }

    private fun splitTrips(sorted: List<Checkoff>): List<List<Checkoff>> {
        val trips = mutableListOf<MutableList<Checkoff>>()
        for (c in sorted) {
            val last = trips.lastOrNull()?.lastOrNull()
            if (last == null || Duration.between(last.at, c.at) > TRIP_GAP) trips += mutableListOf(c) else trips.last() += c
        }
        return trips
    }
}
