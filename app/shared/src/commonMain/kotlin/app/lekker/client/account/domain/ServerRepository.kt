package app.lekker.client.account.domain

import app.lekker.client.domain.Fetched

/** What the server says about itself. */
interface ServerRepository {
    /** Which version it runs, under "version". */
    fun health(): Fetched<Map<String, String>>
}
