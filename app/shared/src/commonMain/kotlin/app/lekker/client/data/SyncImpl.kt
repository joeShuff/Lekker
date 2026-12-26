package app.lekker.client.data

import app.lekker.client.domain.Session
import app.lekker.client.domain.SessionState
import app.lekker.client.domain.Sync
import app.lekker.client.timers.domain.Timers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

class SyncImpl(private val session: Session, private val live: LiveUpdates, private val timers: Timers) : Sync {
    override suspend fun run(): Unit = coroutineScope {
        launch { session.refresh() }
        launch {
            // They're only for whoever was signed in.
            session.state.collect { if (it is SessionState.SignedOut || it is SessionState.NeedsServer) timers.clear() }
        }
        session.state.map { (it as? SessionState.SignedIn)?.household?.id }.distinctUntilChanged().collectLatest { household ->
            if (household != null) live.run()
        }
    }
}
