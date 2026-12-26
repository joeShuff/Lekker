package app.lekker.client.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.uikit.LocalUIViewController
import platform.UIKit.UIActivityViewController
import platform.UIKit.popoverPresentationController

@Composable
actual fun rememberShare(): (String) -> Unit {
    val screen = LocalUIViewController.current
    return { text ->
        val sheet = UIActivityViewController(activityItems = listOf(text), applicationActivities = null)
        // An iPad shows it as a bubble, which has to point at something.
        sheet.popoverPresentationController?.sourceView = screen.view
        screen.presentViewController(sheet, animated = true, completion = null)
    }
}
