package app.lekker.client.timers.ui

import androidx.compose.runtime.Composable

/** What stops timers from ringing properly when Lekker isn't open. */
enum class AlarmTrouble { Silent, Late }

/** Whether the phone lets Lekker's timers ring. */
interface AlarmAccess {
    val trouble: AlarmTrouble?

    /** Asks to show notifications. Phones only show the question once or twice, then remember the answer. */
    fun ask()

    /** Opens the phone's settings where [trouble] can be fixed. */
    fun openSettings()
}

/** Checked again each time the app comes back to the front. */
@Composable
expect fun rememberAlarmAccess(): AlarmAccess
