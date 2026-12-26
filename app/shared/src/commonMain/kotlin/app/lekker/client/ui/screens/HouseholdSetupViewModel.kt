package app.lekker.client.ui.screens

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import app.lekker.auth.MeResponse
import app.lekker.client.domain.Session
import app.lekker.client.ui.action
import app.lekker.client.ui.components.string
import app.lekker.client.ui.textField

class HouseholdSetupViewModel(me: MeResponse, private val session: Session, saved: SavedStateHandle) : ViewModel() {
    val name = saved.textField("name", "${me.displayName}'s home")
    val code = saved.textField("code")
    val creating = action()
    val joining = action()
    private val signingOut = action()

    fun create() = creating.run { session.createHousehold(name.string) }

    fun join() = joining.run { session.joinHousehold(code.string) }

    fun signOut() = signingOut.run { session.signOut() }
}
