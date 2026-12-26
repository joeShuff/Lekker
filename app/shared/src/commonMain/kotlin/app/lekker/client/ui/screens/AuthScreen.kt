package app.lekker.client.ui.screens

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import app.lekker.client.ui.components.ErrorText
import app.lekker.client.ui.components.Field
import app.lekker.client.ui.components.FormScreen
import app.lekker.client.ui.components.LinkButton
import app.lekker.client.ui.components.Logo
import app.lekker.client.ui.components.PrimaryButton
import org.koin.compose.viewmodel.koinViewModel

/** Sign in, or create an account with an invite code. */
@Composable
fun AuthScreen(server: String, viewModel: AuthViewModel = koinViewModel()) {
    val registering = viewModel.registering
    val canType = !viewModel.submitting.busy
    FormScreen {
        Logo()
        Text(
            "Signing in to ${server.substringAfter("://")}",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        if (server.startsWith("http://")) {
            Text(
                "This address isn't https, so anyone on the same network could read your password. Only use it at home.",
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
                textAlign = TextAlign.Center,
            )
        }
        if (registering) {
            Field(
                "Your name",
                viewModel.name,
                enabled = canType,
                keyboard = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                autofill = ContentType.PersonFullName,
            )
        }
        Field(
            "Email",
            viewModel.email,
            enabled = canType,
            keyboard = KeyboardOptions(keyboardType = KeyboardType.Email, autoCorrectEnabled = false),
            autofill = if (registering) ContentType.NewUsername else ContentType.Username,
        )
        Field(
            "Password",
            viewModel.password,
            enabled = canType,
            password = true,
            hint = if (registering) "At least 8 characters" else null,
            keyboard = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
            autofill = if (registering) ContentType.NewPassword else ContentType.Password,
            onDone = if (registering) null else viewModel::submit,
        )
        if (registering) {
            Field(
                "Invite code",
                viewModel.inviteCode,
                enabled = canType,
                capitals = true,
                hint = "Ask someone in your household for one. The first account on a new server doesn't need it.",
                keyboard = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, autoCorrectEnabled = false),
                onDone = viewModel::submit,
            )
        }
        ErrorText(viewModel.submitting.error)
        PrimaryButton(
            if (registering) "Create account" else "Sign in",
            viewModel::submit,
            Modifier.fillMaxWidth(),
            enabled = viewModel.ready,
            busy = viewModel.submitting.busy,
        )
        LinkButton(if (registering) "Already have an account? Sign in" else "New here? Create an account", viewModel::switchForm)
        LinkButton("Use a different server", viewModel::changeServer)
    }
}
