package app.lekker.client.ui.screens

import androidx.lifecycle.ViewModel
import app.lekker.client.domain.Session

class ComingSoonViewModel(private val session: Session) : ViewModel() {
    fun webAddress(path: String) = session.server.orEmpty() + path
}
