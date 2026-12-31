package app.lekker.client.account.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardCapitalization
import app.lekker.client.ui.components.ErrorText
import app.lekker.client.ui.components.Field
import app.lekker.client.ui.components.Panel
import app.lekker.client.ui.components.PrimaryButton
import app.lekker.client.ui.components.SecondaryButton
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

/** Starts a household, or joins one with an invite code. Either way it becomes the open one. */
@Composable
fun HouseholdForms(defaultName: String, viewModel: HouseholdFormsViewModel = koinViewModel { parametersOf(defaultName) }) {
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
}
