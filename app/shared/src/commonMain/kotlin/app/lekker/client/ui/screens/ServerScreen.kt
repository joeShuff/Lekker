package app.lekker.client.ui.screens

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import app.lekker.client.ui.components.ErrorText
import app.lekker.client.ui.components.Field
import app.lekker.client.ui.components.FormScreen
import app.lekker.client.ui.components.Logo
import app.lekker.client.ui.components.PrimaryButton
import org.koin.compose.viewmodel.koinViewModel

/** The first screen: everyone runs their own Lekker, so the app has to be told where it is. */
@Composable
fun ServerScreen(viewModel: ServerViewModel = koinViewModel()) {
    FormScreen {
        Logo()
        Text("Cook it, shop it, freeze it.", style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        Text(
            "Where is your Lekker? It's the address you open in the browser.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Field(
            "Server address",
            viewModel.address,
            enabled = !viewModel.connecting.busy,
            placeholder = "lekker.example.com",
            keyboard = KeyboardOptions(keyboardType = KeyboardType.Uri, autoCorrectEnabled = false),
            onDone = viewModel::connect,
        )
        ErrorText(viewModel.connecting.error)
        PrimaryButton(
            "Connect",
            viewModel::connect,
            Modifier.fillMaxWidth(),
            enabled = viewModel.address.text.isNotBlank(),
            busy = viewModel.connecting.busy,
        )
    }
}
