package app.lekker.client.ui.screens

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import app.lekker.client.LocalLekker
import app.lekker.client.ui.components.ErrorText
import app.lekker.client.ui.components.Field
import app.lekker.client.ui.components.FormScreen
import app.lekker.client.ui.components.LinkButton
import app.lekker.client.ui.components.Logo
import app.lekker.client.ui.components.PrimaryButton
import app.lekker.client.ui.components.rememberAction
import app.lekker.client.ui.components.string

/** Sign in, or create an account with an invite code. */
@Composable
fun AuthScreen(server: String) {
    val session = LocalLekker.current.session
    val submit = rememberAction()
    var registering by rememberSaveable { mutableStateOf(false) }
    val name = rememberTextFieldState()
    val email = rememberTextFieldState()
    // Not saved: see Field.
    val password = remember { TextFieldState() }
    val inviteCode = rememberTextFieldState()

    val onSubmit = {
        submit.run {
            if (registering) {
                session.register(name.string, email.string, password.string, inviteCode.string)
            } else {
                session.signIn(email.string, password.string)
            }
        }
    }
    val ready = email.text.isNotBlank() && password.text.isNotEmpty() && (!registering || name.text.isNotBlank())

    FormScreen {
        Logo()
        Text(
            "Signing in to ${server.substringAfter("://")}",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        if (registering) {
            Field(
                "Your name",
                name,
                keyboard = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                autofill = ContentType.PersonFullName,
            )
        }
        Field(
            "Email",
            email,
            keyboard = KeyboardOptions(keyboardType = KeyboardType.Email, autoCorrectEnabled = false),
            autofill = if (registering) ContentType.NewUsername else ContentType.Username,
        )
        Field(
            "Password",
            password,
            password = true,
            hint = if (registering) "At least 8 characters" else null,
            keyboard = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
            autofill = if (registering) ContentType.NewPassword else ContentType.Password,
            onDone = if (registering) null else onSubmit,
        )
        if (registering) {
            Field(
                "Invite code",
                inviteCode,
                capitals = true,
                hint = "Ask someone in your household for one. The first account on a new server doesn't need it.",
                keyboard = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, autoCorrectEnabled = false),
                onDone = onSubmit,
            )
        }
        ErrorText(submit.error)
        PrimaryButton(
            if (registering) "Create account" else "Sign in",
            onSubmit,
            Modifier.fillMaxWidth(),
            enabled = ready,
            busy = submit.busy,
        )
        LinkButton(if (registering) "Already have an account? Sign in" else "New here? Create an account", {
            submit.clearError()
            registering = !registering
        })
        LinkButton("Use a different server", session::changeServer)
    }
}
