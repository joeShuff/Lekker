package app.lekker.client

import androidx.compose.ui.window.ComposeUIViewController
import app.lekker.client.offline.SavedFiles
import app.lekker.client.timers.IosAlarms
import app.lekker.client.timers.TimerNotifications
import app.lekker.client.ui.theme.MatchSystemBars
import com.russhwolf.settings.ExperimentalSettingsImplementation
import com.russhwolf.settings.KeychainSettings
import io.ktor.client.engine.darwin.Darwin
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.io.files.Path
import platform.Foundation.NSApplicationSupportDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSURL
import platform.Foundation.NSURLIsExcludedFromBackupKey
import platform.Foundation.NSUserDomainMask
import platform.UIKit.UIViewController
import platform.UserNotifications.UNUserNotificationCenter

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
        alarms = IosAlarms,
        files = SavedFiles(savedFilesFolder()),
    )
}

/** A folder of the app's own that iOS never clears out, unlike its cache folder, as it holds changes nobody else has yet. */
@OptIn(ExperimentalForeignApi::class)
private fun savedFilesFolder(): Path? {
    val manager = NSFileManager.defaultManager
    val support = manager.URLForDirectory(NSApplicationSupportDirectory, NSUserDomainMask, null, create = true, error = null)
    val folder: NSURL = support?.URLByAppendingPathComponent("lekker") ?: return null
    manager.createDirectoryAtURL(folder, withIntermediateDirectories = true, attributes = null, error = null)
    folder.setResourceValue(true, forKey = NSURLIsExcludedFromBackupKey, error = null)
    return folder.path?.let { Path(it) }
}

/** iOS doesn't hold on to this itself. */
private val notifications by lazy { TimerNotifications(lekker::openRecipe) }

/** Run as the app starts, or iOS doesn't say which notification opened it. */
@Suppress("unused")
fun start() {
    UNUserNotificationCenter.currentNotificationCenter().delegate = notifications
}

/** What the Xcode project shows. */
@Suppress("FunctionName", "unused")
fun MainViewController(): UIViewController = ComposeUIViewController { App(lekker) { theme, dark -> MatchSystemBars(theme, dark) } }
