package app.lekker.client.timers.data

import app.lekker.client.timers.domain.Alarms
import app.lekker.client.timers.domain.KitchenTimer
import app.lekker.client.timers.domain.formatSeconds
import app.lekker.client.timers.domain.nowMs
import platform.Foundation.NSNumber
import platform.UserNotifications.UNMutableNotificationContent
import platform.UserNotifications.UNNotification
import platform.UserNotifications.UNNotificationPresentationOptionBanner
import platform.UserNotifications.UNNotificationPresentationOptionList
import platform.UserNotifications.UNNotificationPresentationOptionSound
import platform.UserNotifications.UNNotificationPresentationOptions
import platform.UserNotifications.UNNotificationRequest
import platform.UserNotifications.UNNotificationResponse
import platform.UserNotifications.UNNotificationSound
import platform.UserNotifications.UNTimeIntervalNotificationTrigger
import platform.UserNotifications.UNUserNotificationCenter
import platform.UserNotifications.UNUserNotificationCenterDelegateProtocol
import platform.darwin.NSObject

private const val RECIPE = "recipe"
private const val STEP = "step"

/** Schedules a notification for the end of each timer. timer.wav in the Xcode project rings for half a minute, the most iOS allows. */
object IosAlarms : Alarms {
    private val center = UNUserNotificationCenter.currentNotificationCenter()

    override fun set(timer: KitchenTimer) {
        cancel(timer.id)
        val seconds = ((timer.endsAt ?: return) - nowMs()) / 1000.0
        val content = UNMutableNotificationContent().apply {
            setTitle("Time's up: ${timer.recipeName}")
            setBody("Step ${timer.step}, ${formatSeconds(timer.seconds)}: ${timer.text}")
            setSound(UNNotificationSound.soundNamed("timer.wav"))
            setUserInfo(mapOf<Any?, Any?>(RECIPE to timer.recipeId, STEP to timer.step))
        }
        val trigger = UNTimeIntervalNotificationTrigger.triggerWithTimeInterval(seconds.coerceAtLeast(0.1), repeats = false)
        center.addNotificationRequest(UNNotificationRequest.requestWithIdentifier(name(timer.id), content, trigger), null)
    }

    override fun cancel(id: Int) {
        center.removePendingNotificationRequestsWithIdentifiers(listOf(name(id)))
        center.removeDeliveredNotificationsWithIdentifiers(listOf(name(id)))
    }

    private fun name(id: Int) = "timer-$id"
}

/** Lets timers ring while the app is open too, and opens the recipe when one is tapped. */
class TimerNotifications(private val onOpen: (recipeId: Long, step: Int) -> Unit) : NSObject(), UNUserNotificationCenterDelegateProtocol {
    override fun userNotificationCenter(
        center: UNUserNotificationCenter,
        willPresentNotification: UNNotification,
        withCompletionHandler: (UNNotificationPresentationOptions) -> Unit,
    ) = withCompletionHandler(
        UNNotificationPresentationOptionBanner or UNNotificationPresentationOptionList or UNNotificationPresentationOptionSound,
    )

    override fun userNotificationCenter(
        center: UNUserNotificationCenter,
        didReceiveNotificationResponse: UNNotificationResponse,
        withCompletionHandler: () -> Unit,
    ) {
        val info = didReceiveNotificationResponse.notification.request.content.userInfo
        val recipe = number(info[RECIPE])
        if (recipe != null) onOpen(recipe, number(info[STEP])?.toInt() ?: 0)
        withCompletionHandler()
    }

    /** iOS hands numbers back as its own kind or as Kotlin's, depending on the version. */
    private fun number(value: Any?): Long? = (value as? NSNumber)?.longLongValue ?: (value as? Number)?.toLong()
}
