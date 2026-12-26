package app.lekker.client.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.lekker.client.domain.Fetched
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch

/** Keeps [fetched] fresh until the view model is cleared, and gives it back. */
fun <T : Any> ViewModel.watch(fetched: Fetched<T>): Fetched<T> {
    viewModelScope.launch { fetched.keepFresh() }
    return fetched
}
