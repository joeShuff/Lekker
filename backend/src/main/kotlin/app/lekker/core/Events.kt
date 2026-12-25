package app.lekker.core

import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map

class EventBus {
    // Dropping the oldest means one phone that stops reading misses its own events, and not everyone else theirs.
    private val flow = MutableSharedFlow<Pair<Long, ChangeEvent>>(extraBufferCapacity = 512, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    fun publish(householdId: Long, topic: String, id: Long? = null) {
        flow.tryEmit(householdId to ChangeEvent(topic, id))
    }

    fun subscribe(householdId: Long): Flow<ChangeEvent> =
        flow.filter { it.first == householdId }.map { it.second }
}
