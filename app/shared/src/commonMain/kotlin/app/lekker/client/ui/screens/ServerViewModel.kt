package app.lekker.client.ui.screens

import androidx.compose.foundation.text.input.TextFieldState
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import app.lekker.client.domain.Session
import app.lekker.client.ui.action
import app.lekker.client.ui.components.string
import app.lekker.client.ui.textField

class ServerViewModel(private val session: Session, saved: SavedStateHandle) : ViewModel() {
    val address: TextFieldState = saved.textField("address")
    val connecting = action()

    fun connect() = connecting.run { session.connect(address.string) }
}
