package cat.company.wandervault.data.notification

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import cat.company.wandervault.MainActivity
import cat.company.wandervault.R

/** Posts and dismisses the app's trip notifications. */
internal object TripNotifications {
    private const val CHANNEL_ID = "trip_reminders"

    /** Tag of the daily update, of which there is one per trip. */
    const val TAG_DAILY = "trip_reminder"

    private const val TAG_EVENT_PREFIX = "trip_event_"

    /** Tag for the reminders of one [kind] of event, of which there is one per stop. */
    fun eventTag(kind: String) = TAG_EVENT_PREFIX + kind

    /** Creates the notification channel. Safe to call repeatedly. */
    fun createChannel(context: Context) {
        val channel = NotificationChannel(
            CHANNEL_ID,
            context.getString(R.string.notification_channel_name),
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = context.getString(R.string.notification_channel_description)
        }
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    /** Whether the user lets the app post notifications. Always true before Android 13. */
    fun canPost(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED

    /** Posts a notification that opens the trip, replacing an earlier one with the same [tag] and [id]. */
    @SuppressLint("MissingPermission") // Checked by canPost(), which lint cannot see into.
    fun post(context: Context, tag: String, id: Int, tripId: Int, title: String, text: String) {
        if (!canPost(context)) return
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(MainActivity.EXTRA_TRIP_ID, tripId)
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            tripId,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()
        NotificationManagerCompat.from(context).notify(tag, id, notification)
    }

    /** Dismisses every trip notification on screen. */
    fun dismissAll(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.activeNotifications
            .filter { it.tag == TAG_DAILY || it.tag?.startsWith(TAG_EVENT_PREFIX) == true }
            .forEach { manager.cancel(it.tag, it.id) }
    }
}
