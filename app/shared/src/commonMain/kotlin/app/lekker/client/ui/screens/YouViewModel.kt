package app.lekker.client.ui.screens

import androidx.lifecycle.ViewModel
import app.lekker.client.domain.Session
import app.lekker.client.ui.action

class YouViewModel(private val session: Session) : ViewModel() {
    val server = session.server.orEmpty()
    val signingOut = action()

    fun signOut() = signingOut.run { session.signOut() }
}
