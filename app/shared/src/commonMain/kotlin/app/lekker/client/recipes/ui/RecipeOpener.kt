package app.lekker.client.recipes.ui

import app.lekker.client.ui.RecipeRoute
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** A recipe to go to, asked for from outside the app, like by tapping a timer's notification. */
class RecipeOpener {
    private val _waiting = MutableStateFlow<RecipeRoute?>(null)
    val waiting: StateFlow<RecipeRoute?> = _waiting.asStateFlow()

    fun open(id: Long, step: Int) {
        _waiting.value = RecipeRoute(id, step)
    }

    /** It's on screen now. */
    fun opened() {
        _waiting.value = null
    }
}
