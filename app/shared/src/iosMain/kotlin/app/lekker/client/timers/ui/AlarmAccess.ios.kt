package app.lekker.client.timers.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.LifecycleResumeEffect
import platform.Foundation.NSURL
import platform.UIKit.UIApplication
import platform.UIKit.UIApplicationOpenNotificationSettingsURLString
import platform.UserNotifications.UNAuthorizationOptionAlert
import platform.UserNotifications.UNAuthorizationOptionSound
import platform.UserNotifications.UNAuthorizationStatusAuthorized
import platform.UserNotifications.UNUserNotificationCenter
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue

@Composable
actual fun rememberAlarmAccess(): AlarmAccess {
    val access = remember { IosAlarmAccess() }
    LifecycleResumeEffect(access) {
        access.check()
        onPauseOrDispose {}
    }
    return access
}

private class IosAlarmAccess : AlarmAccess {
    override var trouble by mutableStateOf<AlarmTrouble?>(null)
        private set
    private val center = UNUserNotificationCenter.currentNotificationCenter()

    fun check() = center.getNotificationSettingsWithCompletionHandler { settings ->
        val allowed = settings?.authorizationStatus == UNAuthorizationStatusAuthorized
        dispatch_async(dispatch_get_main_queue()) { trouble = if (allowed) null else AlarmTrouble.Silent }
    }

    override fun ask() =
        center.requestAuthorizationWithOptions(UNAuthorizationOptionAlert or UNAuthorizationOptionSound) { _, _ -> check() }

    override fun openSettings() {
        val url = NSURL.URLWithString(UIApplicationOpenNotificationSettingsURLString) ?: return
        UIApplication.sharedApplication.openURL(url, emptyMap<Any?, Any>(), null)
    }
}
