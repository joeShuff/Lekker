package app.lekker.client.data

import app.lekker.client.domain.Photos
import app.lekker.client.domain.Session
import app.lekker.client.domain.SessionState
import app.lekker.client.domain.Sync
import app.lekker.client.offline.data.Outbox
import app.lekker.client.timers.domain.Timers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

class SyncImpl(
    private val session: Session,
    private val live: LiveUpdates,
    private val outbox: Outbox,
    private val timers: Timers,
    private val cache: Cache,
    private val photos: Photos,
) : Sync {
    override suspend fun run(): Unit = coroutineScope {
        launch { session.refresh() }
        launch {
            session.state.collect { if (it is SessionState.SignedOut || it is SessionState.NeedsServer) signedOut() }
        }
        session.state.map { (it as? SessionState.SignedIn)?.household?.id }.distinctUntilChanged().collectLatest { household ->
            if (household == null) return@collectLatest
            coroutineScope {
                launch { outbox.run() }
                live.run()
            }
        }
    }

    /** Clears what's only for whoever was signed in. Changes they hadn't saved yet stay until they're back. */
    private fun signedOut() {
        timers.clear()
        cache.clear()
        photos.clear()
    }
}
