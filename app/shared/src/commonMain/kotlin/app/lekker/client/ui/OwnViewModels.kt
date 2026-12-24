package app.lekker.client.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.rememberViewModelStoreOwner

/**
 * Gives [content] view models of its own, which last until it leaves the screen and survive the phone being turned.
 * Pages in the tabs don't need it: navigation does the same for each of them.
 */
@Composable
fun OwnViewModels(content: @Composable () -> Unit) =
    CompositionLocalProvider(LocalViewModelStoreOwner provides rememberViewModelStoreOwner(), content = content)
