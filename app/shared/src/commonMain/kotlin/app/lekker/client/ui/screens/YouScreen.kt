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
import app.lekker.client.LocalLekker
import app.lekker.client.data.SessionState
import app.lekker.client.resources.Res
import app.lekker.client.resources.ic_aisles
import app.lekker.client.resources.ic_carrot
import app.lekker.client.resources.ic_store
import app.lekker.client.ui.AislesRoute
import app.lekker.client.ui.IngredientsRoute
import app.lekker.client.ui.ListsAndShopsRoute
import app.lekker.client.ui.LocalNavigator
import app.lekker.client.ui.components.OpenRow
import app.lekker.client.ui.components.Page
import app.lekker.client.ui.components.Panel
import app.lekker.client.ui.components.RowGroup
import app.lekker.client.ui.components.SecondaryButton
import app.lekker.client.ui.components.rememberAction

/** Who is signed in, and where. Account and household settings join it later. */
@Composable
fun YouScreen(state: SessionState.SignedIn) {
    val session = LocalLekker.current.session
    val navigator = LocalNavigator.current
    val signOut = rememberAction()
    Page("You") { padding ->
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(padding).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Panel {
                Detail("Signed in as", state.me.displayName, state.me.email)
                Detail("Household", state.household.name)
                Detail("Server", session.server.orEmpty())
            }
            RowGroup {
                OpenRow("Ingredients", { navigator.open(IngredientsRoute) }, icon = Res.drawable.ic_carrot)
                OpenRow("Aisles", { navigator.open(AislesRoute) }, icon = Res.drawable.ic_aisles)
                OpenRow("Lists and shops", { navigator.open(ListsAndShopsRoute) }, icon = Res.drawable.ic_store)
            }
            SecondaryButton("Sign out", { signOut.run { session.signOut() } }, Modifier.fillMaxWidth(), busy = signOut.busy)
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
