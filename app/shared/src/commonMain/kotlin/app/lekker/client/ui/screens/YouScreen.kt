package app.lekker.client.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.lekker.client.domain.SessionState
import app.lekker.client.ui.components.Page
import app.lekker.client.ui.components.Panel
import app.lekker.client.ui.components.SecondaryButton
import org.koin.compose.viewmodel.koinViewModel

/** Who is signed in, and where. Account and household settings join it later. */
@Composable
fun YouScreen(state: SessionState.SignedIn, viewModel: YouViewModel = koinViewModel()) {
    Page("You") { padding ->
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(padding).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Panel {
                Detail("Signed in as", state.me.displayName, state.me.email)
                Detail("Household", state.household.name)
                Detail("Server", viewModel.server)
            }
            SecondaryButton("Sign out", viewModel::signOut, Modifier.fillMaxWidth(), busy = viewModel.signingOut.busy)
        }
    }
}

@Composable
private fun Detail(label: String, vararg lines: String) {
    Column {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        lines.forEach { Text(it) }
    }
}
