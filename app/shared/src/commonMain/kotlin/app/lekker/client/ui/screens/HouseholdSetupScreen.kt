package app.lekker.client.ui.screens

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import app.lekker.auth.MeResponse
import app.lekker.client.ui.components.ErrorText
import app.lekker.client.ui.components.Field
import app.lekker.client.ui.components.FormScreen
import app.lekker.client.ui.components.LinkButton
import app.lekker.client.ui.components.Panel
import app.lekker.client.ui.components.PrimaryButton
import app.lekker.client.ui.components.SecondaryButton
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

/** For an account that isn't in a household yet: start one, or join someone else's. */
@Composable
fun HouseholdSetupScreen(me: MeResponse, viewModel: HouseholdSetupViewModel = koinViewModel { parametersOf(me) }) {
    FormScreen {
        Text("Hi ${me.displayName}", style = MaterialTheme.typography.headlineSmall)
        Text(
            "Recipes, lists and the freezer belong to a household. Start one, or join someone else's.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Panel {
            Field("Household name", viewModel.name, enabled = !viewModel.creating.busy, onDone = viewModel::create)
            ErrorText(viewModel.creating.error)
            PrimaryButton(
                "Create household",
                viewModel::create,
                Modifier.fillMaxWidth(),
                enabled = viewModel.name.text.isNotBlank(),
                busy = viewModel.creating.busy,
            )
        }
        Panel {
            Field(
                "Invite code",
                viewModel.code,
                enabled = !viewModel.joining.busy,
                capitals = true,
                placeholder = "e.g. 7KQ2XA9B",
                keyboard = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, autoCorrectEnabled = false),
                onDone = viewModel::join,
            )
            ErrorText(viewModel.joining.error)
            SecondaryButton(
                "Join household",
                viewModel::join,
                Modifier.fillMaxWidth(),
                enabled = viewModel.code.text.isNotBlank(),
                busy = viewModel.joining.busy,
            )
        }
        LinkButton("Sign out", viewModel::signOut)
    }
}
