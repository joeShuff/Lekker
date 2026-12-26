package app.lekker.client.timers

import android.app.AlarmManager
import android.content.Context
import android.os.Build

/** Whether the phone lets Lekker ring at an exact time. */
internal fun Context.canAlarmExactly() =
    Build.VERSION.SDK_INT < Build.VERSION_CODES.S || getSystemService(AlarmManager::class.java).canScheduleExactAlarms()
