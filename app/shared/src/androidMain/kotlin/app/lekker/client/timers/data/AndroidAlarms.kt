package app.lekker.client.timers.data

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import app.lekker.client.R
import app.lekker.client.data.lekkerJson
import app.lekker.client.timers.canAlarmExactly
import app.lekker.client.timers.domain.Alarms
import app.lekker.client.timers.domain.KitchenTimer
import app.lekker.client.timers.domain.Timers
import app.lekker.client.timers.domain.formatSeconds

private const val RINGING = "timers"
private const val RUNG = "timers-rung"
private const val TIMER = "timer"
private const val QUIET = "quiet"

/** How long it rings if nobody stops it. */
private const val RING_FOR = 60_000L

/** Sets alarms with the phone. Each wakes [AlarmReceiver], which shows a notification that rings. */
class AndroidAlarms(private val context: Context) : Alarms {
    override fun set(timer: KitchenTimer) {
        cancel(timer.id)
        context.setAlarm(timer, timer.endsAt ?: return, quiet = false)
    }

    override fun cancel(id: Int) {
        context.getSystemService(AlarmManager::class.java).cancel(context.alarmIntent(id))
        context.getSystemService(NotificationManager::class.java).cancel(id)
    }
}

/** One per timer: setting another replaces it. */
private fun Context.alarmIntent(id: Int, fill: Intent.() -> Unit = {}): PendingIntent {
    val intent = Intent(this, AlarmReceiver::class.java).apply(fill)
    return PendingIntent.getBroadcast(this, id, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
}

private fun Context.setAlarm(timer: KitchenTimer, at: Long, quiet: Boolean) {
    val alarms = getSystemService(AlarmManager::class.java)
    val alarm = alarmIntent(timer.id) {
        putExtra(TIMER, lekkerJson.encodeToString(timer))
        putExtra(QUIET, quiet)
    }
    when {
        !canAlarmExactly() -> alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, alarm)
        quiet -> alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, alarm)
        // The kind clock apps use, which a sleeping phone never holds back.
        else -> alarms.setAlarmClock(AlarmManager.AlarmClockInfo(at, openStep(timer)), alarm)
    }
}

/** Shows a finished timer: ringing at first, then without a sound after a minute. */
class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val timer = lekkerJson.decodeFromString<KitchenTimer>(intent.getStringExtra(TIMER) ?: return)
        val quiet = intent.getBooleanExtra(QUIET, false)
        val notifications = context.getSystemService(NotificationManager::class.java)
        context.createChannels(notifications)
        if (quiet) {
            // Swiped away already, so don't bring it back.
            if (notifications.activeNotifications.none { it.id == timer.id }) return
            notifications.cancel(timer.id)
        }
        val notification = Notification.Builder(context, if (quiet) RUNG else RINGING)
            .setSmallIcon(R.drawable.ic_timer)
            .setContentTitle("Time's up: ${timer.recipeName}")
            .setContentText("Step ${timer.step}, ${formatSeconds(timer.seconds)}: ${timer.text}")
            .setCategory(Notification.CATEGORY_ALARM)
            .setContentIntent(context.openStep(timer))
            .setAutoCancel(true)
            .build()
        // Repeats the sound until the notification goes.
        if (!quiet) notification.flags = notification.flags or Notification.FLAG_INSISTENT
        notifications.notify(timer.id, notification)
        if (!quiet) context.setAlarm(timer, System.currentTimeMillis() + RING_FOR, quiet = true)
    }
}

private fun Context.createChannels(notifications: NotificationManager) {
    val ringing = NotificationChannel(RINGING, "Timers", NotificationManager.IMPORTANCE_HIGH).apply {
        val alarm = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM), alarm)
        enableVibration(true)
        vibrationPattern = longArrayOf(0, 300, 150, 300, 750)
    }
    val rung = NotificationChannel(RUNG, "Timers that have finished ringing", NotificationManager.IMPORTANCE_LOW)
    notifications.createNotificationChannels(listOf(ringing, rung))
}

private const val RECIPE = "app.lekker.recipe"
private const val STEP = "app.lekker.step"

private fun Context.openStep(timer: KitchenTimer): PendingIntent {
    val open = packageManager.getLaunchIntentForPackage(packageName)!!
        .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
        .putExtra(RECIPE, timer.recipeId)
        .putExtra(STEP, timer.step)
    return PendingIntent.getActivity(this, timer.id, open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
}

/** The recipe and step of the timer whose notification was tapped, if that's what opened the app. */
fun Intent.tappedTimer(): Pair<Long, Int>? =
    if (hasExtra(RECIPE)) getLongExtra(RECIPE, 0) to getIntExtra(STEP, 0) else null
