package app.lekker.client.data

import app.lekker.client.domain.Session
import app.lekker.client.domain.SessionState
import app.lekker.client.domain.Sync
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

class SyncImpl(private val session: Session, private val live: LiveUpdates) : Sync {
    override suspend fun run(): Unit = coroutineScope {
        launch { session.refresh() }
        session.state.map { (it as? SessionState.SignedIn)?.household?.id }.distinctUntilChanged().collectLatest { household ->
            if (household != null) live.run()
        }
    }
}
