package app.lekker.client

import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.WindowState
import androidx.compose.ui.window.singleWindowApplication
import app.lekker.client.offline.data.SavedFiles
import app.lekker.client.timers.domain.Alarms
import app.lekker.client.timers.domain.NoAlarms
import com.russhwolf.settings.PreferencesSettings
import com.russhwolf.settings.Settings
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.okhttp.OkHttp
import java.util.prefs.Preferences
import org.koin.dsl.module

/** A phone-sized window on the computer, for trying screens without a phone or emulator. */
fun main() {
    startLekker(
        module {
            single<Settings> { PreferencesSettings(Preferences.userRoot().node("app/lekker/dev")) }
            single<HttpClientEngine> { OkHttp.create() }
            single<Alarms> { NoAlarms }
            single { SavedFiles() }
        },
    )
    singleWindowApplication(WindowState(size = DpSize(412.dp, 892.dp)), title = "Lekker") { App() }
}
