package app.lekker.client.account

import app.lekker.client.data.Cache
import app.lekker.client.data.Cached

/** What the server says about itself. */
class ServerRepository(private val cache: Cache) {
    /** Which version it runs, under "version". */
    fun health(): Cached<Map<String, String>> = cache.of("/api/health", "version")
}
