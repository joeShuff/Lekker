package app.lekker.client.account.ui

import androidx.lifecycle.ViewModel
import app.lekker.client.domain.Session
import app.lekker.client.domain.ThemeChoice
import app.lekker.client.domain.ThemeSetting
import app.lekker.client.ui.action

class YouViewModel(private val session: Session, private val themeSetting: ThemeSetting) : ViewModel() {
    val server = session.server.orEmpty()
    val theme: ThemeChoice get() = themeSetting.choice

    fun chooseTheme(choice: ThemeChoice) = themeSetting.choose(choice)

    val signingOut = action()

    fun signOut() = signingOut.run { session.signOut() }
}
