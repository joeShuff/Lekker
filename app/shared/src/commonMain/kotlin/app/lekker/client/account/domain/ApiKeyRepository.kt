package app.lekker.client.account.domain

import app.lekker.auth.ApiTokenDto
import app.lekker.auth.NewApiToken
import app.lekker.client.domain.Fetched

/** The keys that let assistants and scripts use Lekker. */
interface ApiKeyRepository {
    fun all(): Fetched<List<ApiTokenDto>>

    /** The answer is the only time the key itself can be seen. */
    suspend fun create(name: String): NewApiToken

    suspend fun remove(id: Long)
}
