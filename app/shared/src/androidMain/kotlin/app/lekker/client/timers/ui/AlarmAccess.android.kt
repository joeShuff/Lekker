package app.lekker.client.timers.ui

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.ManagedActivityResultLauncher
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleResumeEffect
import app.lekker.client.timers.canAlarmExactly

@Composable
actual fun rememberAlarmAccess(): AlarmAccess {
    val context = LocalContext.current
    val access = remember(context) { AndroidAlarmAccess(context) }
    access.launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { access.check() }
    LifecycleResumeEffect(access) {
        access.check()
        onPauseOrDispose {}
    }
    return access
}

private class AndroidAlarmAccess(private val context: Context) : AlarmAccess {
    override var trouble by mutableStateOf<AlarmTrouble?>(null)
        private set
    lateinit var launcher: ManagedActivityResultLauncher<String, Boolean>

    init {
        check()
    }

    fun check() {
        trouble = when {
            !context.getSystemService(NotificationManager::class.java).areNotificationsEnabled() -> AlarmTrouble.Silent
            !context.canAlarmExactly() -> AlarmTrouble.Late
            else -> null
        }
    }

    override fun ask() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    override fun openSettings() {
        val page = if (trouble == AlarmTrouble.Late && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.fromParts("package", context.packageName, null))
        } else {
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        }
        context.startActivity(page)
    }
}
