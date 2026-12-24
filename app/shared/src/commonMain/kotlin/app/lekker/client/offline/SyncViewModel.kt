package app.lekker.client.offline

import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.lekker.client.data.LekkerApi
import app.lekker.client.data.Session
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/** Whether there's a connection, and how the changes made on this phone are getting on. */
class SyncViewModel(private val outbox: Outbox, private val api: LekkerApi, session: Session) : ViewModel() {
    private val owner = session.owner

    /** How many changes haven't been saved yet. */
    val waiting: Int get() = outbox.waiting(owner).size
    val failed: List<Failed> get() = outbox.failed(owner)

    fun dismissFailed() = outbox.dismissFailed(owner)

    val offline: Boolean by lasting { !api.reachable }

    /** Whether saving is taking a while, even though there's a connection. */
    val slow: Boolean by lasting { api.reachable && waiting > 0 }

    /** True once [condition] has been true for a while, so short blips don't flash up. */
    private fun lasting(condition: () -> Boolean): State<Boolean> {
        val lasting = mutableStateOf(false)
        viewModelScope.launch {
            snapshotFlow(condition).collectLatest {
                if (it) delay(1.5.seconds)
                lasting.value = it
            }
        }
        return lasting
    }
}
