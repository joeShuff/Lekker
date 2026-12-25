package app.lekker.client.recipes.ui

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import app.lekker.client.domain.Session
import app.lekker.client.recipes.domain.RecipeRepository
import app.lekker.client.ui.action
import app.lekker.client.ui.components.string
import app.lekker.client.ui.watch
import app.lekker.recipes.RecipeShare
import app.lekker.recipes.RecipeShareInput

/** The public link of the recipe with this [id]: making it, setting it up and ending it. */
class ShareRecipeViewModel(private val id: Long, private val recipes: RecipeRepository, private val session: Session) : ViewModel() {
    private val fetched = watch(recipes.share(id))

    /** Null until it has loaded. */
    val share: RecipeShare? get() = fetched.value
    val url: String? get() = share?.token?.let { "${session.server}/share/$it" }

    val changing = action()
    val error: String? get() = changing.error ?: fetched.error

    private fun save(block: suspend () -> Unit) = changing.run {
        block()
        fetched.refresh()
    }

    fun start() = save { recipes.startSharing(id) }

    fun toggleNotes() = change { RecipeShareInput(showNotes = !it.showNotes) }

    fun toggleComments() = change { RecipeShareInput(showComments = !it.showComments) }

    fun togglePdf() = change { RecipeShareInput(allowPdf = !it.allowPdf) }

    /** Each change saves straight away. */
    private fun change(input: (RecipeShare) -> RecipeShareInput) = save { share?.let { recipes.changeSharing(id, input(it)) } }

    val password = TextFieldState()
    val canSavePassword: Boolean get() = password.text.length >= 4

    /** Whether a new password is being typed. */
    var typingPassword by mutableStateOf(false)
        private set

    fun typePassword() {
        typingPassword = true
    }

    fun cancelPassword() {
        typingPassword = false
        password.clearText()
    }

    fun savePassword() = save {
        recipes.changeSharing(id, RecipeShareInput(password = password.string))
        cancelPassword()
    }

    fun removePassword() = change { RecipeShareInput(password = "") }

    /** Whether we're asking if they're sure. */
    var askingToStop by mutableStateOf(false)

    fun stop() {
        askingToStop = false
        save { recipes.stopSharing(id) }
    }
}
