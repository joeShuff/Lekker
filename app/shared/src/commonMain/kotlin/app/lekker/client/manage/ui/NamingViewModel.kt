package app.lekker.client.manage.ui

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import app.lekker.client.ui.action
import app.lekker.client.ui.components.string

/** For a [NameForm]: something new, or something with this name that has little more to it than that. */
abstract class NamingViewModel(currentName: String?) : ViewModel() {
    val isNew = currentName == null
    val name = TextFieldState(currentName.orEmpty())
    val saving = action()
    val ready: Boolean get() = name.text.isNotBlank()

    fun save() = saving.run { send(name.string.trim()) }

    protected abstract suspend fun send(name: String)

    /** What to ask before deleting it. Null if it can't be deleted. */
    abstract val deleteQuestion: String?

    /** Whether we're asking that. */
    var askingToDelete by mutableStateOf(false)

    fun delete() = saving.run { sendDelete() }

    protected abstract suspend fun sendDelete()
}
