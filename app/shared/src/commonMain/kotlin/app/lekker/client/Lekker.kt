package app.lekker.client

import androidx.compose.runtime.staticCompositionLocalOf
import app.lekker.auth.HouseholdSummary
import app.lekker.client.data.LekkerApi
import app.lekker.client.data.LiveUpdates
import app.lekker.client.data.Preferences
import app.lekker.client.data.Session
import app.lekker.client.data.SessionStore
import app.lekker.client.data.tidy
import app.lekker.client.offline.Outbox
import app.lekker.client.offline.SavedFiles
import app.lekker.client.timers.Alarms
import app.lekker.client.timers.NoAlarms
import app.lekker.client.timers.Timers
import app.lekker.client.ui.RecipeRoute
import app.lekker.client.ui.theme.ThemeSetting
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.annotation.ExperimentalCoilApi
import coil3.network.ktor3.KtorNetworkFetcherFactory
import coil3.request.crossfade
import com.russhwolf.settings.Settings
import io.ktor.client.engine.HttpClientEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Everything the screens share, built once per process by each platform.
 * A platform only brings somewhere safe to keep the sign-in, its HTTP engine, how to ring, and a folder for its files.
 */
class Lekker(
    settings: Settings,
    engine: HttpClientEngine,
    alarms: Alarms = NoAlarms,
    internal val files: SavedFiles = SavedFiles(),
    /** For changes that have to finish even when their screen has gone. */
    val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main),
) {
    private val store = SessionStore(settings)
    val preferences = Preferences(settings)
    val theme = ThemeSetting(settings)
    val api = LekkerApi(store, engine)
    val session = Session(api, store)
    val live = LiveUpdates(api, session)
    val outbox = Outbox(api, session, live, files, scope)
    val timers = Timers(settings, alarms)

    init {
        scope.launch(files.background) { files.tidy(all = false) }
    }

    private val _opening = MutableStateFlow<RecipeRoute?>(null)

    /** A recipe to go to, asked for from outside the app. */
    internal val opening = _opening.asStateFlow()

    /** Opens a recipe at a step, for a timer's notification. */
    fun openRecipe(id: Long, step: Int) {
        _opening.value = RecipeRoute(id, step)
    }

    internal fun opened() {
        _opening.value = null
    }

    private var loader: ImageLoader? = null

    /** Loads and keeps photos. */
    @OptIn(ExperimentalCoilApi::class)
    internal fun images(context: PlatformContext): ImageLoader = loader
        ?: ImageLoader.Builder(context).components { add(KtorNetworkFetcherFactory(api.http)) }.crossfade(true).build().also { loader = it }

    /** Clears what's only for whoever was signed in. Changes they hadn't saved yet stay until they're back. */
    internal fun signedOut() {
        timers.clear()
        loader?.memoryCache?.clear()
        val photos = loader?.diskCache
        scope.launch(files.background) {
            files.tidy(all = true)
            photos?.clear()
        }
    }
}

/** The household that's open, for the pages inside the tabs. */
val LocalHousehold = staticCompositionLocalOf<HouseholdSummary> { error("Only pages inside the tabs have a household") }

/** The app's [Lekker], for any screen that needs data. */
val LocalLekker = staticCompositionLocalOf<Lekker> { error("Wrap the screen in App()") }
