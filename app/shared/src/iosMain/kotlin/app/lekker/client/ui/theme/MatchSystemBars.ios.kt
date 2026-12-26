package app.lekker.client.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.uikit.LocalUIViewController
import app.lekker.client.domain.ThemeChoice
import platform.UIKit.UIUserInterfaceStyle

/** Has the phone draw what's round the app, such as the clock at the top, to go with a [dark] or light app. */
@Composable
fun MatchSystemBars(choice: ThemeChoice, dark: Boolean) {
    val screen = LocalUIViewController.current
    SideEffect {
        // On the window, so that the phone's own share sheet and keyboard go along with it.
        (screen.view.window ?: return@SideEffect).overrideUserInterfaceStyle = when (choice) {
            ThemeChoice.System -> UIUserInterfaceStyle.UIUserInterfaceStyleUnspecified
            ThemeChoice.Light -> UIUserInterfaceStyle.UIUserInterfaceStyleLight
            ThemeChoice.Dark -> UIUserInterfaceStyle.UIUserInterfaceStyleDark
        }
    }
}
