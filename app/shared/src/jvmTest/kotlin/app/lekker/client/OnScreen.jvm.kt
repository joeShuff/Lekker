package app.lekker.client

import androidx.compose.runtime.Composable

@Composable
actual fun OnScreen(content: @Composable () -> Unit) = content()
