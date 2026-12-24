package app.lekker.core

import kotlinx.serialization.Serializable

/**
 * A change inside a household. Clients listen on /api/events and refetch the
 * matching data, which is how lists stay in sync between phones.
 */
@Serializable
data class ChangeEvent(val topic: String, val id: Long? = null)
