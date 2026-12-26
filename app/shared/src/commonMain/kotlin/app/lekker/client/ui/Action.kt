package app.lekker.client.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.lekker.client.domain.LekkerException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** Something a button does on the server: whether it's running, and what went wrong last time. */
class Action(private val scope: CoroutineScope) {
    var busy by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set

    /** Whether it worked. A sheet closes itself [WhenDone]. */
    var done by mutableStateOf(false)
        private set

    /** Runs [block] unless the last one is still going, so a double tap only counts once. */
    fun run(block: suspend () -> Unit) {
        if (busy) return
        busy = true
        error = null
        done = false
        scope.launch {
            try {
                block()
                done = true
            } catch (e: LekkerException) {
                error = e.message
            } finally {
                busy = false
            }
        }
    }

    fun clearError() {
        error = null
    }
}

/** Runs [then] once [action] has worked. */
@Composable
fun WhenDone(action: Action, then: () -> Unit) {
    if (action.done) LaunchedEffect(action) { then() }
}

/** Stops when the view model is cleared. */
fun ViewModel.action() = Action(viewModelScope)
