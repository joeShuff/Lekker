package app.lekker.client.imports

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import app.lekker.client.data.rememberData
import app.lekker.client.resources.Res
import app.lekker.client.resources.ic_chef_hat
import app.lekker.client.resources.ic_download
import app.lekker.client.resources.ic_file_archive
import app.lekker.client.resources.ic_flask
import app.lekker.client.resources.ic_link
import app.lekker.client.ui.ImportFormRoute
import app.lekker.client.ui.ImportRunRoute
import app.lekker.client.ui.LocalNavigator
import app.lekker.client.ui.ago
import app.lekker.client.ui.components.ErrorText
import app.lekker.client.ui.components.OpenRow
import app.lekker.client.ui.components.Page
import app.lekker.client.ui.components.PageList
import app.lekker.client.ui.components.RowCard
import app.lekker.client.ui.components.RowGroup
import app.lekker.client.ui.components.SectionLabel
import app.lekker.client.ui.dayOf
import app.lekker.imports.ImportProviderDto
import app.lekker.imports.ImportRunDto
import app.lekker.imports.RunStatus
import org.jetbrains.compose.resources.DrawableResource

/** The icons plugins may ask for, by their Lucide name. */
private val icons = mapOf(
    "chef-hat" to Res.drawable.ic_chef_hat,
    "link" to Res.drawable.ic_link,
    "file-archive" to Res.drawable.ic_file_archive,
    "flask" to Res.drawable.ic_flask,
)

private fun providerIcon(name: String): DrawableResource = icons[name] ?: Res.drawable.ic_download

/** Every place Lekker can import from with the ways to do it, and recent imports. */
@Composable
fun ImportScreen() {
    val navigator = LocalNavigator.current
    val providers = rememberData<List<ImportProviderDto>>("/api/import/providers", "imports")
    val runs = rememberData<List<ImportRunDto>>("/api/import/runs", "imports")
    Page({ Text("Import") }, back = navigator::back) { padding ->
        PageList(padding, spacing = 24.dp) {
            item {
                Text("Bring recipes and meal history in from somewhere else.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (providers.value == null) {
                item { if (providers.error != null) ErrorText(providers.error) else CircularProgressIndicator() }
            }
            providers.value.orEmpty().forEach { provider ->
                item(key = provider.id) {
                    Column {
                        SectionLabel(provider.name)
                        RowGroup {
                            provider.actions.forEachIndexed { index, action ->
                                if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
                                OpenRow(
                                    action.name,
                                    { navigator.open(ImportFormRoute(provider.id, action.id)) },
                                    action.description,
                                    providerIcon(provider.icon),
                                )
                            }
                        }
                    }
                }
            }
            val recent = runs.value.orEmpty()
            if (recent.isNotEmpty()) {
                item(key = "recent") {
                    Column {
                        SectionLabel("Recent imports")
                        RowCard(recent, { it.id }) { run ->
                            OpenRow(
                                "${run.providerName} · ${run.actionName}",
                                { navigator.open(ImportRunRoute(run.id)) },
                                "${status(run.status)} · ${ago(dayOf(run.startedAt))}",
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun status(status: RunStatus) = when (status) {
    RunStatus.RUNNING -> "Running"
    RunStatus.PREVIEWED -> "Waiting for you"
    RunStatus.DONE -> "Done"
    RunStatus.FAILED -> "Failed"
}
