package app.lekker.client.account.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import app.lekker.client.account.domain.ServerRepository
import app.lekker.client.domain.Session
import app.lekker.client.domain.ThemeChoice
import app.lekker.client.domain.ThemeSetting
import app.lekker.client.ui.action
import app.lekker.client.ui.watch

class YouViewModel(private val session: Session, private val themeSetting: ThemeSetting, server: ServerRepository) : ViewModel() {
    private val health = watch(server.health())

    val server = session.server.orEmpty()
    val serverVersion: String? get() = health.value?.get("version")
    val theme: ThemeChoice get() = themeSetting.choice

    fun chooseTheme(choice: ThemeChoice) = themeSetting.choose(choice)

    var changingPassword by mutableStateOf(false)
        private set

    /** Whether they've just changed it. */
    var passwordChanged by mutableStateOf(false)
        private set

    fun changePassword() {
        passwordChanged = false
        changingPassword = true
    }

    fun closePassword(changed: Boolean) {
        passwordChanged = changed
        changingPassword = false
    }

    val signingOut = action()

    fun signOut() = signingOut.run { session.signOut() }
}
