package app.lekker.client.account

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import app.lekker.auth.ApiTokenDto
import app.lekker.auth.ApiTokenInput
import app.lekker.auth.NewApiToken
import app.lekker.client.LocalLekker
import app.lekker.client.data.rememberData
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
import app.lekker.client.ui.components.rememberAction
import app.lekker.client.ui.components.string
import app.lekker.client.ui.dayOf
import app.lekker.client.ui.rememberShare
import app.lekker.client.ui.shortDate
import org.jetbrains.compose.resources.painterResource

/** Not one of the server's topics: keys are only ever changed here. */
private const val TOPIC = "tokens"

/** Letting assistants and Home Assistant use Lekker, with keys they sign in with. */
@Composable
fun ApiKeysScreen() {
    val lekker = LocalLekker.current
    val keys = rememberData<List<ApiTokenDto>>("/api/tokens", TOPIC)
    val change = rememberAction()
    var created by remember { mutableStateOf<NewApiToken?>(null) }
    var removing by remember { mutableStateOf<ApiTokenDto?>(null) }
    val address = "${lekker.session.server}/api/mcp"

    Page({ Text("AI assistants and API keys") }, back = LocalNavigator.current::back) { padding ->
        PageList(padding, spacing = 24.dp) {
            item {
                Panel {
                    Text("AI assistants", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Let Claude or another assistant read and change your recipes, shopping list, meal plan and freezer. " +
                            "Add Lekker to it as an MCP server at this address, signed in with an API key from below.",
                    )
                    Shareable(address, "Send address")
                }
            }
            item {
                Panel {
                    Text("New API key", style = MaterialTheme.typography.titleMedium)
                    val key = created
                    if (key == null) {
                        Text("Each key is yours and works in this household only. Remove a key to cut off whatever uses it.")
                        NewKeyForm(busy = change.busy) { name ->
                            change.run {
                                created = lekker.api.post<NewApiToken, ApiTokenInput>("/api/tokens", ApiTokenInput(name))
                                lekker.live.changed(TOPIC)
                            }
                        }
                    } else {
                        Text("Here's the key for “${key.name}”. Keep it somewhere safe now: it won't be shown again.")
                        Shareable(key.token, "Send key")
                        Text("For Claude Code, run:")
                        Shareable(claudeCommand(address, key.token), "Send command")
                        LinkButton("Done", { created = null })
                    }
                    ErrorText(change.error ?: keys.error)
                }
            }
            val all = keys.value.orEmpty()
            if (all.isNotEmpty()) {
                item {
                    SectionLabel("Your keys")
                    RowGroup {
                        all.forEachIndexed { index, key ->
                            if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
                            KeyRow(key) { removing = key }
                        }
                    }
                }
            }
        }
    }

    removing?.let { key ->
        Confirm("Remove the key “${key.name}”? Whatever uses it stops working.", "Remove", {
            change.run {
                lekker.api.delete("/api/tokens/${key.id}")
                lekker.live.changed(TOPIC)
            }
        }, { removing = null })
    }
}

/** The setup command for Claude Code, with the key filled in. */
fun claudeCommand(address: String, key: String) =
    """claude mcp add --transport http lekker $address --header "Authorization: Bearer $key""""

@Composable
private fun NewKeyForm(busy: Boolean, onCreate: (String) -> Unit) {
    val name = rememberTextFieldState("Claude")
    Field("Name", name, placeholder = "e.g. Claude on my laptop")
    PrimaryButton("Create key", { onCreate(name.string.trim()) }, Modifier.fillMaxWidth(), enabled = name.text.isNotBlank(), busy = busy)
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
