package app.lekker.core

import io.ktor.http.HttpStatusCode
import java.util.concurrent.ConcurrentHashMap

/**
 * Slows down guessing a password: [max] tries per key in [windowMillis], then a 429 until it has passed.
 * Keyed by what's being guessed, such as a link or an email address, rather than by visitor, since behind a reverse proxy everyone can look the same.
 */
class GuessLimit(private val max: Int = 10, private val windowMillis: Long = 15 * 60_000, private val clock: () -> Long = System::currentTimeMillis) {
    private data class Tries(val since: Long, val count: Int)

    private val tries = ConcurrentHashMap<String, Tries>()

    /** Counts a try before it's checked, so many sent at once count too. */
    fun check(key: String) {
        val now = clock()
        tries.values.removeIf { now - it.since >= windowMillis }
        val t = tries.merge(key, Tries(now, 1)) { old, _ -> old.copy(count = old.count + 1) }!!
        if (t.count > max) throw ApiError(HttpStatusCode.TooManyRequests, "Too many tries. Wait 15 minutes and try again")
    }

    fun reset(key: String) {
        tries.remove(key)
    }
}
