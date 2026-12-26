package app.lekker.client.ui.screens

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.text.style.TextAlign
import app.lekker.auth.MeResponse
import app.lekker.client.account.ui.HouseholdForms
import app.lekker.client.ui.components.FormScreen
import app.lekker.client.ui.components.LinkButton
import org.koin.compose.viewmodel.koinViewModel

/** For an account that isn't in a household yet: start one, or join someone else's. */
@Composable
fun HouseholdSetupScreen(me: MeResponse, viewModel: HouseholdSetupViewModel = koinViewModel()) {
    FormScreen {
        Text("Hi ${me.displayName}", style = MaterialTheme.typography.headlineSmall)
        Text(
            "Recipes, lists and the freezer belong to a household. Start one, or join someone else's.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        HouseholdForms("${me.displayName}'s home")
        LinkButton("Sign out", viewModel::signOut)
    }
}
