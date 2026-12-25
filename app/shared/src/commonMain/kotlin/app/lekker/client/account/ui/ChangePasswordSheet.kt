package app.lekker.client.account.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.text.input.KeyboardType
import app.lekker.client.ui.WhenDone
import app.lekker.client.ui.components.ErrorText
import app.lekker.client.ui.components.Field
import app.lekker.client.ui.components.PrimaryButton
import app.lekker.client.ui.components.Sheet
import org.koin.compose.viewmodel.koinViewModel

/** Changing your password. [onClose] is told whether it was changed. */
@Composable
fun ChangePasswordSheet(onClose: (changed: Boolean) -> Unit) = Sheet("Change password", { onClose(false) }) {
    val viewModel: ChangePasswordViewModel = koinViewModel()
    WhenDone(viewModel.changing) { onClose(true) }
    val canType = !viewModel.changing.busy
    val keyboard = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false)
    Text("This signs you out on every other device. API keys keep working until you remove them.")
    Field("Current password", viewModel.current, enabled = canType, password = true, keyboard = keyboard, autofill = ContentType.Password)
    Field(
        "New password",
        viewModel.new,
        enabled = canType,
        password = true,
        hint = "At least 8 characters",
        keyboard = keyboard,
        autofill = ContentType.NewPassword,
        onDone = viewModel::change,
    )
    ErrorText(viewModel.changing.error)
    PrimaryButton("Change password", viewModel::change, Modifier.fillMaxWidth(), enabled = viewModel.ready, busy = viewModel.changing.busy)
}
