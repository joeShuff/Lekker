package app.lekker.client.account

import androidx.lifecycle.ViewModel
import app.lekker.client.data.Session
import app.lekker.client.ui.action
import app.lekker.client.ui.theme.ThemeChoice
import app.lekker.client.ui.theme.ThemeSetting

class YouViewModel(private val session: Session, private val themeSetting: ThemeSetting) : ViewModel() {
    val server = session.server.orEmpty()
    val theme: ThemeChoice get() = themeSetting.choice

    fun chooseTheme(choice: ThemeChoice) = themeSetting.choose(choice)

    val signingOut = action()

    fun signOut() = signingOut.run { session.signOut() }
}
