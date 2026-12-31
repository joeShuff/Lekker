package app.lekker.client.account.ui

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import app.lekker.client.domain.Session
import app.lekker.client.ui.action
import app.lekker.client.ui.components.string
import app.lekker.client.ui.textField

class HouseholdFormsViewModel(defaultName: String, private val session: Session, saved: SavedStateHandle) : ViewModel() {
    val name = saved.textField("name", defaultName)
    val code = saved.textField("code")
    val creating = action()
    val joining = action()

    fun create() = creating.run { session.createHousehold(name.string) }

    fun join() = joining.run { session.joinHousehold(code.string) }
}
