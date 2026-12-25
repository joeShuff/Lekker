package app.lekker.client.domain

import kotlin.random.Random
import kotlin.time.Clock

/** Temporary ids are far above any the server gives out, and always 16 digits so they can be found again. */
private const val TEMPORARY = 4_000_000_000_000_000
private var lastTemporary = 0L

internal fun isTemporary(id: Long) = id >= TEMPORARY

/** An id for something the server hasn't heard of yet. */
internal fun temporaryId(): Long {
    // The random part keeps it apart from ones made before the app was last opened, on a clock that has since changed.
    val now = TEMPORARY + Clock.System.now().toEpochMilliseconds() * 1000 + Random.nextInt(1000)
    lastTemporary = maxOf(lastTemporary + 1, now)
    return lastTemporary
}
