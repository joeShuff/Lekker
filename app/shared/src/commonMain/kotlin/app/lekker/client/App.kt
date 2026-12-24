package app.lekker.client

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import app.lekker.client.data.Cache
import app.lekker.client.data.LiveUpdates
import app.lekker.client.data.Photos
import app.lekker.client.data.Session
import app.lekker.client.data.SessionState
import app.lekker.client.offline.Outbox
import app.lekker.client.timers.Timers
import app.lekker.client.ui.MainScreen
import app.lekker.client.ui.OwnViewModels
import app.lekker.client.ui.screens.AuthScreen
import app.lekker.client.ui.screens.HouseholdSetupScreen
import app.lekker.client.ui.screens.ServerScreen
import app.lekker.client.ui.theme.LekkerTheme
import app.lekker.client.ui.theme.ThemeChoice
import app.lekker.client.ui.theme.ThemeSetting
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import org.koin.compose.viewmodel.koinViewModel

/** Who is signed in, which decides the screen, and keeping up with the server while the app is on screen. */
class AppViewModel(
    private val session: Session,
    private val live: LiveUpdates,
    private val outbox: Outbox,
    private val timers: Timers,
    private val cache: Cache,
    private val photos: Photos,
    private val themeSetting: ThemeSetting,
) : ViewModel() {
    val state = session.state
    val theme: ThemeChoice get() = themeSetting.choice

    /** Runs until cancelled. */
    suspend fun keepUpToDate(): Unit = coroutineScope {
        launch { session.refresh() }
        launch {
            session.state.collect { if (it is SessionState.SignedOut || it is SessionState.NeedsServer) signedOut() }
        }
        session.state.map { (it as? SessionState.SignedIn)?.household?.id }.distinctUntilChanged().collectLatest { household ->
            if (household == null) return@collectLatest
            coroutineScope {
                launch { outbox.run() }
                live.run()
            }
        }
    }

    /** Clears what's only for whoever was signed in. Changes they hadn't saved yet stay until they're back. */
    private fun signedOut() {
        timers.clear()
        cache.clear()
        photos.clear()
    }
}

/**
 * The whole app. Every platform shows this and nothing else, after [startLekker].
 * [matchSystemBars] has the phone draw what's round it to go with the theme.
 */
@Composable
fun App(
    viewModel: AppViewModel = koinViewModel(),
    matchSystemBars: @Composable (choice: ThemeChoice, dark: Boolean) -> Unit = { _, _ -> },
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(viewModel, lifecycle) { lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { viewModel.keepUpToDate() } }

    val theme = viewModel.theme
    val dark = if (theme == ThemeChoice.System) isSystemInDarkTheme() else theme == ThemeChoice.Dark
    matchSystemBars(theme, dark)
    LekkerTheme(dark) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            when (val s = state) {
                SessionState.NeedsServer -> OwnViewModels { ServerScreen() }
                is SessionState.SignedOut -> OwnViewModels { AuthScreen(s.server) }
                is SessionState.NeedsHousehold -> OwnViewModels { HouseholdSetupScreen(s.me) }
                // Another household starts afresh, so no page keeps showing the last one's data.
                is SessionState.SignedIn -> key(s.household.id) { OwnViewModels { MainScreen(s) } }
            }
        }
    }
}
