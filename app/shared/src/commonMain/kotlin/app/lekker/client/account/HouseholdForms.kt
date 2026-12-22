package app.lekker.client.account

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardCapitalization
import app.lekker.client.LocalLekker
import app.lekker.client.ui.components.ErrorText
import app.lekker.client.ui.components.Field
import app.lekker.client.ui.components.Panel
import app.lekker.client.ui.components.PrimaryButton
import app.lekker.client.ui.components.SecondaryButton
import app.lekker.client.ui.components.rememberAction
import app.lekker.client.ui.components.string

/** Starts a household, or joins one with an invite code. Either way it becomes the open one. */
@Composable
fun HouseholdForms(defaultName: String) {
    val session = LocalLekker.current.session
    val create = rememberAction()
    val join = rememberAction()
    val name = rememberTextFieldState(defaultName)
    val code = rememberTextFieldState()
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
}
