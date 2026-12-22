package app.lekker.client

import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.WindowState
import androidx.compose.ui.window.singleWindowApplication
import com.russhwolf.settings.PreferencesSettings
import io.ktor.client.engine.okhttp.OkHttp
import java.util.prefs.Preferences

/** A phone-sized window on the computer, for trying screens without a phone or emulator. */
fun main() {
    val lekker = Lekker(PreferencesSettings(Preferences.userRoot().node("app/lekker/dev")), OkHttp.create())
    singleWindowApplication(WindowState(size = DpSize(412.dp, 892.dp)), title = "Lekker") { App(lekker) }
}
