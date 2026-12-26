package app.lekker.client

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
import app.lekker.client.domain.Session
import app.lekker.client.domain.SessionState
import app.lekker.client.domain.Sync
import app.lekker.client.ui.MainScreen
import app.lekker.client.ui.OwnViewModels
import app.lekker.client.ui.screens.AuthScreen
import app.lekker.client.ui.screens.HouseholdSetupScreen
import app.lekker.client.ui.screens.ServerScreen
import app.lekker.client.ui.theme.LekkerTheme
import org.koin.compose.viewmodel.koinViewModel

/** Who is signed in, which decides the screen. */
class AppViewModel(session: Session, private val sync: Sync) : ViewModel() {
    val state = session.state

    /** Runs until cancelled. */
    suspend fun keepUpToDate() = sync.run()
}

/** The whole app. Every platform shows this and nothing else, after [startLekker]. */
@Composable
fun App(viewModel: AppViewModel = koinViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(viewModel, lifecycle) { lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { viewModel.keepUpToDate() } }

    LekkerTheme {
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
