package app.lekker.client

import androidx.compose.ui.window.ComposeUIViewController
import app.lekker.client.offline.data.SavedFiles
import app.lekker.client.timers.data.IosAlarms
import app.lekker.client.timers.data.TimerNotifications
import app.lekker.client.timers.domain.Alarms
import app.lekker.client.ui.theme.MatchSystemBars
import com.russhwolf.settings.ExperimentalSettingsImplementation
import com.russhwolf.settings.KeychainSettings
import com.russhwolf.settings.Settings
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.darwin.Darwin
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.io.files.Path
import org.koin.dsl.module
import platform.Foundation.NSApplicationSupportDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSURL
import platform.Foundation.NSURLComponents
import platform.Foundation.NSURLIsExcludedFromBackupKey
import platform.Foundation.NSURLQueryItem
import platform.Foundation.NSUserDefaults
import platform.Foundation.NSUserDomainMask
import platform.UIKit.UIViewController
import platform.UserNotifications.UNUserNotificationCenter

/** What only iOS can make. */
@OptIn(ExperimentalSettingsImplementation::class)
private val iosModule = module {
    // The keychain, as it holds the sign-in.
    single<Settings> { KeychainSettings(service = "app.lekker.session").also(::forgetDeletedApp) }
    single<HttpClientEngine> {
        Darwin.create {
            configureSession {
                // LekkerApi sends the session cookie itself. iOS would otherwise keep and send its own copy.
                HTTPCookieStorage = null
                HTTPShouldSetCookies = false
            }
        }
    }
    single<Alarms> { IosAlarms }
    single { SavedFiles(savedFilesFolder()) }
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
private val notifications = TimerNotifications(::openRecipe)

/**
 * The keychain outlives the app, but these defaults don't: without the mark, the app has just been installed, and a
 * sign-in still in the keychain is from before it was deleted. Whoever has the phone now may be someone else.
 */
private fun forgetDeletedApp(keychain: Settings) {
    val defaults = NSUserDefaults.standardUserDefaults
    if (defaults.boolForKey("installed")) return
    keychain.clear()
    defaults.setBool(true, forKey = "installed")
}

/** The Xcode project calls this once, as the app starts. */
@Suppress("unused")
fun startLekker() {
    startLekker(iosModule)
    // This early, or iOS doesn't say which notification opened it.
    UNUserNotificationCenter.currentNotificationCenter().delegate = notifications
}

/** The share extension, in iosApp/ShareExtension, opens the app with `io.github.joeshuff.lekker://import?shared=…`. */
@Suppress("unused")
fun openUrl(url: NSURL) {
    if (url.host != "import") return
    val query = NSURLComponents.componentsWithURL(url, resolvingAgainstBaseURL = false)?.queryItems.orEmpty()
    query.filterIsInstance<NSURLQueryItem>().find { it.name == "shared" }?.value?.let(::importShared)
}

/** What the Xcode project shows. */
@Suppress("FunctionName", "unused")
fun MainViewController(): UIViewController = ComposeUIViewController { App { theme, dark -> MatchSystemBars(theme, dark) } }
