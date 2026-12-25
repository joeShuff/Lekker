package app.lekker.client.account.ui

import androidx.compose.foundation.text.input.TextFieldState
import androidx.lifecycle.ViewModel
import app.lekker.client.domain.Session
import app.lekker.client.ui.action
import app.lekker.client.ui.components.string

class ChangePasswordViewModel(private val session: Session) : ViewModel() {
    // Not saved: that would write them to disk when the phone puts the app away.
    val current = TextFieldState()
    val new = TextFieldState()

    val changing = action()
    val ready: Boolean get() = current.text.isNotEmpty() && new.text.length >= 8

    fun change() {
        if (ready) changing.run { session.changePassword(current.string, new.string) }
    }
}
