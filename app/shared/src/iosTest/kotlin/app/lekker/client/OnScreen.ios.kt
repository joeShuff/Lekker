package app.lekker.client

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.uikit.LocalUIViewController
import platform.UIKit.UIViewController

@Composable
actual fun OnScreen(content: @Composable () -> Unit) =
    CompositionLocalProvider(LocalUIViewController provides remember { UIViewController() }, content = content)
