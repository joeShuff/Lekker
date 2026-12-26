package app.lekker.client.ui

import androidx.compose.runtime.Composable

/** Hands text to another app, or to the clipboard, by the phone's own share sheet. */
@Composable
expect fun rememberShare(): (String) -> Unit
