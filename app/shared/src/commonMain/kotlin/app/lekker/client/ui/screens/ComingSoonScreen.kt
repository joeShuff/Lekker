package app.lekker.client.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.lekker.client.ui.components.Page
import app.lekker.client.ui.components.SecondaryButton
import org.koin.compose.viewmodel.koinViewModel

/** Holds the place of a page the app doesn't have yet, with a way to the web version of it. */
@Composable
fun ComingSoonScreen(title: String, webPath: String, viewModel: ComingSoonViewModel = koinViewModel()) {
    val browser = LocalUriHandler.current
    Page(title) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                "This page isn't in the app yet.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            SecondaryButton("Open it in the browser", { browser.openUri(viewModel.webAddress(webPath)) })
        }
    }
}
