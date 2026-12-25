package app.lekker.client.offline.domain

import app.lekker.client.domain.Owner
import kotlinx.serialization.Serializable

/** A change the server turned down after the person had moved on. */
@Serializable
data class Failed(val owner: Owner, val label: String, val reason: String)

/** How the changes made on this phone by whoever is signed in are getting on. */
interface PendingChanges {
    /** Whether the server can be reached. */
    val reachable: Boolean

    /** How many the server doesn't have yet. */
    val waiting: Int
    val failed: List<Failed>

    fun dismissFailed()
}
