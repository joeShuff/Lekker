package app.lekker.client.ui.screens

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import app.lekker.auth.MeResponse
import app.lekker.client.LocalLekker
import app.lekker.client.ui.components.ErrorText
import app.lekker.client.ui.components.Field
import app.lekker.client.ui.components.FormScreen
import app.lekker.client.ui.components.LinkButton
import app.lekker.client.ui.components.Panel
import app.lekker.client.ui.components.PrimaryButton
import app.lekker.client.ui.components.SecondaryButton
import app.lekker.client.ui.components.rememberAction
import app.lekker.client.ui.components.string

/** For an account that isn't in a household yet: start one, or join someone else's. */
@Composable
fun HouseholdSetupScreen(me: MeResponse) {
    val session = LocalLekker.current.session
    val create = rememberAction()
    val join = rememberAction()
    val signOut = rememberAction()
    val name = rememberTextFieldState("${me.displayName}'s home")
    val code = rememberTextFieldState()

    FormScreen {
        Text("Hi ${me.displayName}", style = MaterialTheme.typography.headlineSmall)
        Text(
            "Recipes, lists and the freezer belong to a household. Start one, or join someone else's.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Panel {
            val submit = { create.run { session.createHousehold(name.string) } }
            Field("Household name", name, onDone = submit)
            ErrorText(create.error)
            PrimaryButton("Create household", submit, Modifier.fillMaxWidth(), enabled = name.text.isNotBlank(), busy = create.busy)
        }
        Panel {
            val submit = { join.run { session.joinHousehold(code.string) } }
            Field(
                "Invite code",
                code,
                capitals = true,
                placeholder = "e.g. 7KQ2XA9B",
                keyboard = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, autoCorrectEnabled = false),
                onDone = submit,
            )
            ErrorText(join.error)
            SecondaryButton("Join household", submit, Modifier.fillMaxWidth(), enabled = code.text.isNotBlank(), busy = join.busy)
        }
        LinkButton("Sign out", { signOut.run { session.signOut() } })
    }
}
