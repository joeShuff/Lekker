package app.lekker.client.account.ui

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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.lekker.client.domain.SessionState
import app.lekker.client.domain.ThemeChoice
import app.lekker.client.resources.Res
import app.lekker.client.resources.ic_aisles
import app.lekker.client.resources.ic_bot
import app.lekker.client.resources.ic_carrot
import app.lekker.client.resources.ic_download
import app.lekker.client.resources.ic_house
import app.lekker.client.resources.ic_store
import app.lekker.client.ui.AislesRoute
import app.lekker.client.ui.ApiKeysRoute
import app.lekker.client.ui.HouseholdRoute
import app.lekker.client.ui.ImportRoute
import app.lekker.client.ui.IngredientsRoute
import app.lekker.client.ui.ListsAndShopsRoute
import app.lekker.client.ui.LocalNavigator
import app.lekker.client.ui.components.OpenRow
import app.lekker.client.ui.components.Page
import app.lekker.client.ui.components.Panel
import app.lekker.client.ui.components.RowGroup
import app.lekker.client.ui.components.SecondaryButton
import app.lekker.client.ui.components.SectionLabel
import app.lekker.client.ui.components.Segments
import app.lekker.client.ui.theme.link
import org.koin.compose.viewmodel.koinViewModel

/** Who is signed in, and the way to everything that isn't a tab. */
@Composable
fun YouScreen(state: SessionState.SignedIn, viewModel: YouViewModel = koinViewModel()) {
    val navigator = LocalNavigator.current
    Page("You") { padding ->
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(padding).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Panel {
                Column {
                    val faint = MaterialTheme.colorScheme.onSurfaceVariant
                    Text(state.me.displayName, style = MaterialTheme.typography.titleMedium)
                    Text(state.me.email, color = faint)
                    Text(viewModel.server, style = MaterialTheme.typography.bodySmall, color = faint)
                }
            }
            RowGroup {
                OpenRow(state.household.name, { navigator.open(HouseholdRoute) }, "People, units and features", Res.drawable.ic_house)
                OpenRow("Ingredients", { navigator.open(IngredientsRoute) }, icon = Res.drawable.ic_carrot)
                val shopping = state.household.features.shopping
                if (shopping) OpenRow("Aisles", { navigator.open(AislesRoute) }, icon = Res.drawable.ic_aisles)
                if (shopping) OpenRow("Lists and shops", { navigator.open(ListsAndShopsRoute) }, icon = Res.drawable.ic_store)
                OpenRow("Import", { navigator.open(ImportRoute) }, icon = Res.drawable.ic_download)
                OpenRow("AI assistants and API keys", { navigator.open(ApiKeysRoute) }, icon = Res.drawable.ic_bot)
            }
            Column {
                SectionLabel("Appearance on this phone")
                Segments(ThemeChoice.entries, viewModel.theme, { it.label }, viewModel::chooseTheme)
            }
            if (viewModel.passwordChanged) Text("Your password has been changed.", color = MaterialTheme.colorScheme.link)
            SecondaryButton("Change password", viewModel::changePassword, Modifier.fillMaxWidth())
            SecondaryButton("Sign out", viewModel::signOut, Modifier.fillMaxWidth(), busy = viewModel.signingOut.busy)
            viewModel.serverVersion?.let {
                Text(
                    "Server version $it",
                    Modifier.fillMaxWidth(),
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
    if (viewModel.changingPassword) ChangePasswordSheet(viewModel::closePassword)
}
