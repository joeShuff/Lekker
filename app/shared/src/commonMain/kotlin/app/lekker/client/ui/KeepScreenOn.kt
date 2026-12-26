package app.lekker.client.ui

import androidx.compose.runtime.Composable

/** Stops the phone from dimming and locking while this is shown. */
@Composable
expect fun KeepScreenOn()
