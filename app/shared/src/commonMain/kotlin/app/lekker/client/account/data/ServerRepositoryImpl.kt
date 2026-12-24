package app.lekker.client.account.data

import app.lekker.client.account.domain.ServerRepository
import app.lekker.client.data.Cache
import app.lekker.client.data.Cached

/** What the server says about itself. */
class ServerRepositoryImpl(private val cache: Cache) : ServerRepository {
    override fun health(): Cached<Map<String, String>> = cache.of("/api/health", "version")
}
