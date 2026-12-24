package app.lekker.client.account

import app.lekker.auth.ApiTokenDto
import app.lekker.auth.ApiTokenInput
import app.lekker.auth.NewApiToken
import app.lekker.client.data.Cache
import app.lekker.client.data.Cached
import app.lekker.client.data.LekkerApi
import app.lekker.client.data.LiveUpdates

/** Not one of the server's topics: keys are only ever changed here. */
private const val TOPIC = "tokens"

/** The API keys part of the server's API, which calls them tokens. */
class ApiKeyRepository(private val cache: Cache, private val api: LekkerApi, private val live: LiveUpdates) {
    fun all(): Cached<List<ApiTokenDto>> = cache.of("/api/tokens", TOPIC)

    /** The answer is the only time the key itself can be seen. */
    suspend fun create(name: String): NewApiToken {
        val created: NewApiToken = api.post("/api/tokens", ApiTokenInput(name))
        live.changed(TOPIC)
        return created
    }

    suspend fun remove(id: Long) {
        api.delete("/api/tokens/$id")
        live.changed(TOPIC)
    }
}
