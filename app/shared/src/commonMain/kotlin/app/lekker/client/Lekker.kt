package app.lekker.client

import androidx.compose.runtime.staticCompositionLocalOf
import app.lekker.client.data.LekkerApi
import app.lekker.client.data.LiveUpdates
import app.lekker.client.data.Session
import app.lekker.client.data.SessionStore
import com.russhwolf.settings.Settings
import io.ktor.client.engine.HttpClientEngine

/**
 * Everything the screens share, built once per process by each platform.
 * A platform only brings somewhere safe to keep the sign-in, and its HTTP engine.
 */
class Lekker(settings: Settings, engine: HttpClientEngine) {
    private val store = SessionStore(settings)
    val api = LekkerApi(store, engine)
    val session = Session(api, store)
    val live = LiveUpdates(api, session)
}

/** The app's [Lekker], for any screen that needs data. */
val LocalLekker = staticCompositionLocalOf<Lekker> { error("Wrap the screen in App()") }
