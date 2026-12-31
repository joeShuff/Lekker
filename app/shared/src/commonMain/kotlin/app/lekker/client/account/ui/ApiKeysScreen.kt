package app.lekker.client.account.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import app.lekker.auth.ApiTokenDto
import app.lekker.client.domain.dayOf
import app.lekker.client.domain.shortDate
import app.lekker.client.resources.Res
import app.lekker.client.resources.ic_share
import app.lekker.client.resources.ic_trash
import app.lekker.client.ui.LocalNavigator
import app.lekker.client.ui.components.Confirm
import app.lekker.client.ui.components.ErrorText
import app.lekker.client.ui.components.Field
import app.lekker.client.ui.components.LinkButton
import app.lekker.client.ui.components.Page
import app.lekker.client.ui.components.PageList
import app.lekker.client.ui.components.Panel
import app.lekker.client.ui.components.PrimaryButton
import app.lekker.client.ui.components.RowGroup
import app.lekker.client.ui.components.SecondaryButton
import app.lekker.client.ui.components.SectionLabel
import app.lekker.client.ui.rememberShare
import org.jetbrains.compose.resources.painterResource
import org.koin.compose.viewmodel.koinViewModel

/** Letting assistants and Home Assistant use Lekker, with keys they sign in with. */
@Composable
fun ApiKeysScreen(viewModel: ApiKeysViewModel = koinViewModel()) {
    Page({ Text("AI assistants and API keys") }, back = LocalNavigator.current::back) { padding ->
        PageList(padding, spacing = 24.dp) {
            item {
                Panel {
                    Text("AI assistants", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Let Claude or another assistant read and change your recipes, shopping list, meal plan and freezer. " +
                            "Add Lekker to it as an MCP server at this address, signed in with an API key from below.",
                    )
                    Shareable(viewModel.address, "Send address")
                }
            }
            item {
                Panel {
                    Text("New API key", style = MaterialTheme.typography.titleMedium)
                    val key = viewModel.created
                    if (key == null) {
                        Text("Each key is yours and works in this household only. Remove a key to cut off whatever uses it.")
                        Field("Name", viewModel.name, placeholder = "e.g. Claude on my laptop")
                        PrimaryButton(
                            "Create key",
                            viewModel::create,
                            Modifier.fillMaxWidth(),
                            enabled = viewModel.name.text.isNotBlank(),
                            busy = viewModel.changing.busy,
                        )
                    } else {
                        Text("Here's the key for “${key.name}”. Keep it somewhere safe now: it won't be shown again.")
                        Shareable(key.token, "Send key")
                        Text("For Claude Code, run:")
                        Shareable(claudeCommand(viewModel.address, key.token), "Send command")
                        LinkButton("Done", viewModel::forgetCreated)
                    }
                    ErrorText(viewModel.error)
                }
            }
            val all = viewModel.keys
            if (all.isNotEmpty()) {
                item {
                    SectionLabel("Your keys")
                    RowGroup {
                        all.forEachIndexed { index, key ->
                            if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
                            KeyRow(key) { viewModel.removing = key }
                        }
                    }
                }
            }
        }
    }

    viewModel.removing?.let { key ->
        Confirm(
            "Remove the key “${key.name}”? Whatever uses it stops working.",
            "Remove",
            { viewModel.remove(key) },
            { viewModel.removing = null },
        )
    }
}

/** Text to be typed somewhere else: it can be selected here, or sent there. */
@Composable
private fun Shareable(text: String, action: String) {
    val share = rememberShare()
    SelectionContainer { Text(text, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodyMedium) }
    SecondaryButton(action, { share(text) }, Modifier.fillMaxWidth(), icon = Res.drawable.ic_share)
}

@Composable
private fun KeyRow(key: ApiTokenDto, onRemove: () -> Unit) {
    fun day(iso: String) = dayOf(iso).let { "${shortDate(it)} ${it.year}" }
    Row(Modifier.padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(key.name)
            Faint("Made ${day(key.createdAt)} · " + (key.lastUsedAt?.let { "last used ${day(it)}" } ?: "not used yet"))
        }
        IconButton(onRemove) { Icon(painterResource(Res.drawable.ic_trash), "Remove key ${key.name}", Modifier.size(20.dp)) }
    }
}
