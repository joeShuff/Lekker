package app.lekker.client.account.ui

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

    val signingOut = action()

    fun signOut() = signingOut.run { session.signOut() }
}
