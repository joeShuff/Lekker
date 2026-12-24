package app.lekker.client.ui.screens

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.saveable
import app.lekker.client.domain.Session
import app.lekker.client.ui.action
import app.lekker.client.ui.components.string
import app.lekker.client.ui.textField

class AuthViewModel(private val session: Session, saved: SavedStateHandle) : ViewModel() {
    val name = saved.textField("name")
    val email = saved.textField("email")
    val inviteCode = saved.textField("inviteCode")

    /** Not saved: that would write it to disk when the phone puts the app away. */
    val password = TextFieldState()

    /** Whether they're creating an account rather than signing in. */
    var registering by saved.saveable { mutableStateOf(false) }
        private set

    val submitting = action()

    val ready: Boolean
        get() = email.text.isNotBlank() && password.text.isNotEmpty() && (!registering || name.text.isNotBlank())

    fun submit() = submitting.run {
        if (registering) {
            session.register(name.string, email.string, password.string, inviteCode.string)
        } else {
            session.signIn(email.string, password.string)
        }
    }

    fun switchForm() {
        submitting.clearError()
        registering = !registering
    }

    fun changeServer() = session.changeServer()
}
