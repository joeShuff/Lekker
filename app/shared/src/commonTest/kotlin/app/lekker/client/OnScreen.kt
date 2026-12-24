package app.lekker.client

import androidx.compose.runtime.Composable

/** What a real phone gives the app and a test doesn't: on iOS, the screen that file pickers and share sheets open over. */
@Composable
expect fun OnScreen(content: @Composable () -> Unit)
