package app.lekker.client

import androidx.compose.ui.window.ComposeUIViewController
import com.russhwolf.settings.ExperimentalSettingsImplementation
import com.russhwolf.settings.KeychainSettings
import io.ktor.client.engine.darwin.Darwin
import platform.UIKit.UIViewController

/** Keeps the sign-in in the keychain. */
@OptIn(ExperimentalSettingsImplementation::class)
private val lekker by lazy {
    Lekker(
        settings = KeychainSettings(service = "app.lekker.session"),
        engine = Darwin.create {
            configureSession {
                // LekkerApi sends the session cookie itself. iOS would otherwise keep and send its own copy.
                HTTPCookieStorage = null
                HTTPShouldSetCookies = false
            }
        },
    )
}

/** What the Xcode project shows. */
@Suppress("FunctionName", "unused")
fun MainViewController(): UIViewController = ComposeUIViewController { App(lekker) }
