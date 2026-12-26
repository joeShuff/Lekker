package app.lekker.client.data

import app.lekker.client.domain.Session
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map

/**
 * Hears about changes made on other phones, so lists stay in step. A screen fetches its data, then fetches it again
 * each time [changes] emits.
 */
class LiveUpdates(private val api: LekkerApi, private val session: Session) {
    /** Topics that changed. Null means anything may have, because we were disconnected. */
    private val topics = MutableSharedFlow<String?>(extraBufferCapacity = 64)

    /** Emits when something under one of these topics may have changed. Topics are the backend's `events.publish` ones. */
    fun changes(vararg wanted: String): Flow<Unit> = topics.filter { it == null || it in wanted }.map { }

    /** Tells the pages about a change made here, without waiting to hear it back from the server. */
    fun changed(topic: String) {
        topics.tryEmit(topic)
    }

    /** Stays connected until cancelled. Runs while the app is on screen and signed in to a household. */
    suspend fun run(): Nothing {
        while (true) {
            try {
                api.listen(onConnected = { topics.emit(null) }) { change ->
                    if (change.topic == "household") session.refresh()
                    topics.emit(change.topic)
                }
            } catch (_: ApiException) {
                delay(3_000)
            }
        }
    }
}
