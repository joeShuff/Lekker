package app.lekker.client

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import app.lekker.client.data.SessionState
import app.lekker.client.ui.MainScreen
import app.lekker.client.ui.screens.AuthScreen
import app.lekker.client.ui.screens.HouseholdSetupScreen
import app.lekker.client.ui.screens.ServerScreen
import app.lekker.client.ui.theme.LekkerTheme
import app.lekker.client.ui.theme.ThemeChoice
import kotlinx.coroutines.launch

/**
 * The whole app. Every platform shows this and nothing else.
 * [matchSystemBars] has the phone draw what's round it to go with the theme.
 */
@Composable
fun App(lekker: Lekker, matchSystemBars: @Composable (choice: ThemeChoice, dark: Boolean) -> Unit = { _, _ -> }) {
    val state by lekker.session.state.collectAsStateWithLifecycle()
    val household = (state as? SessionState.SignedIn)?.household?.id

    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lekker, lifecycle, household) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            launch { lekker.session.refresh() }
            if (household != null) {
                launch { lekker.outbox.run() }
                lekker.live.run()
            }
        }
    }

    val signedOut = state is SessionState.SignedOut || state is SessionState.NeedsServer
    LaunchedEffect(lekker, signedOut) { if (signedOut) lekker.signedOut() }

    CompositionLocalProvider(LocalLekker provides lekker) {
        val theme = lekker.theme.choice
        val dark = if (theme == ThemeChoice.System) isSystemInDarkTheme() else theme == ThemeChoice.Dark
        matchSystemBars(theme, dark)
        LekkerTheme(dark) {
            Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                when (val s = state) {
                    SessionState.NeedsServer -> ServerScreen()
                    is SessionState.SignedOut -> AuthScreen(s.server)
                    is SessionState.NeedsHousehold -> HouseholdSetupScreen(s.me)
                    // Another household starts afresh, so no page keeps showing the last one's data.
                    is SessionState.SignedIn -> key(s.household.id) { MainScreen(s) }
                }
            }
        }
    }
}
