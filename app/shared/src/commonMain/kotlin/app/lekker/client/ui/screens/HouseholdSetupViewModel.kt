package app.lekker.client.ui.screens

import androidx.lifecycle.ViewModel
import app.lekker.client.domain.Session
import app.lekker.client.ui.action

class HouseholdSetupViewModel(private val session: Session) : ViewModel() {
    private val signingOut = action()

    fun signOut() = signingOut.run { session.signOut() }
}
