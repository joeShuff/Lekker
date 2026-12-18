package app.lekker.core

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable

/**
 * A change inside a household. Clients listen on /api/events and refetch the
 * matching data, which is how lists stay in sync between phones.
 */
@Serializable
data class ChangeEvent(val topic: String, val id: Long? = null)

class EventBus {
    private val flow = MutableSharedFlow<Pair<Long, ChangeEvent>>(extraBufferCapacity = 512)

    fun publish(householdId: Long, topic: String, id: Long? = null) {
        flow.tryEmit(householdId to ChangeEvent(topic, id))
    }

    fun subscribe(householdId: Long): Flow<ChangeEvent> =
        flow.filter { it.first == householdId }.map { it.second }
}
