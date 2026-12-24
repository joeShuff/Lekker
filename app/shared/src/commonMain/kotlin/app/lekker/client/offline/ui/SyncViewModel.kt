package app.lekker.client.offline.ui

import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.lekker.client.offline.domain.Failed
import app.lekker.client.offline.domain.PendingChanges
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/** Whether there's a connection, and how the changes made on this phone are getting on. */
class SyncViewModel(private val changes: PendingChanges) : ViewModel() {
    /** How many changes haven't been saved yet. */
    val waiting: Int get() = changes.waiting
    val failed: List<Failed> get() = changes.failed

    fun dismissFailed() = changes.dismissFailed()

    val offline: Boolean by lasting { !changes.reachable }

    /** Whether saving is taking a while, even though there's a connection. */
    val slow: Boolean by lasting { changes.reachable && waiting > 0 }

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
