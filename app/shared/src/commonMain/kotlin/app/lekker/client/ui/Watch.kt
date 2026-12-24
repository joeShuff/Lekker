package app.lekker.client.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.lekker.client.domain.Fetched
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch

/** Keeps one thing fresh at a time, for a page that moves on to others. */
class Watcher<T : Any>(private val scope: CoroutineScope) {
    private var job: Job? = null
    var current by mutableStateOf<Fetched<T>?>(null)
        private set

    /** Moves on to [fetched], or to nothing. */
    fun watch(fetched: Fetched<T>?) {
        if (fetched === current) return
        job?.cancel()
        current = fetched
        job = fetched?.let { scope.launch { it.keepFresh() } }
    }
}

/** Stops when the view model is cleared. */
fun <T : Any> ViewModel.watcher() = Watcher<T>(viewModelScope)

/** Keeps [fetched] fresh until the view model is cleared, and gives it back. */
fun <T : Any> ViewModel.watch(fetched: Fetched<T>): Fetched<T> {
    viewModelScope.launch { fetched.keepFresh() }
    return fetched
}
