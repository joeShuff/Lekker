package app.lekker.client.timers.ui

import androidx.compose.runtime.Composable

/** The desktop build is only for trying screens, so its timers don't ring. */
@Composable
actual fun rememberAlarmAccess(): AlarmAccess = NoAccess

private object NoAccess : AlarmAccess {
    override val trouble = null
    override fun ask() = Unit
    override fun openSettings() = Unit
}
