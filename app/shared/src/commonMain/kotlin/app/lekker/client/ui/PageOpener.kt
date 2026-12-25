package app.lekker.client.ui

import app.lekker.client.imports.domain.WebsiteImport
import app.lekker.client.imports.domain.linkIn
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** A page to go to, asked for from outside the app. It waits for as long as signing in takes. */
class PageOpener {
    private val _waiting = MutableStateFlow<Any?>(null)
    val waiting: StateFlow<Any?> = _waiting.asStateFlow()

    /** For a timer's notification. */
    fun openRecipe(id: Long, step: Int) {
        _waiting.value = RecipeRoute(id, step)
    }

    /**
     * For what was shared to Lekker from another app: the import form, with the link in [text] filled in.
     * It doesn't import by itself, as any app can send something here.
     */
    fun importShared(text: String) {
        _waiting.value = ImportFormRoute(WebsiteImport.PROVIDER, WebsiteImport.ACTION, linkIn(text).orEmpty())
    }

    /** It's on screen now. */
    fun opened() {
        _waiting.value = null
    }
}
