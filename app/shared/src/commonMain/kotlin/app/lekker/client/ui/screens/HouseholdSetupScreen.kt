package app.lekker.client.ui.screens

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.text.style.TextAlign
import app.lekker.auth.MeResponse
import app.lekker.client.LocalLekker
import app.lekker.client.account.HouseholdForms
import app.lekker.client.ui.components.FormScreen
import app.lekker.client.ui.components.LinkButton
import app.lekker.client.ui.components.rememberAction

/** For an account that isn't in a household yet: start one, or join someone else's. */
@Composable
fun HouseholdSetupScreen(me: MeResponse) {
    val session = LocalLekker.current.session
    val signOut = rememberAction()

    FormScreen {
        Text("Hi ${me.displayName}", style = MaterialTheme.typography.headlineSmall)
        Text(
            "Recipes, lists and the freezer belong to a household. Start one, or join someone else's.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        HouseholdForms("${me.displayName}'s home")
        LinkButton("Sign out", { signOut.run { session.signOut() } })
    }
}
