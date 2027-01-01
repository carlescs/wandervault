package cat.company.wandervault.data.notification

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import cat.company.wandervault.domain.repository.TripReminderScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

/**
 * Checks the trip reminders when the alarm for the next one goes off, and plans them again after
 * a restart, an app update or a change of the clock, which remove or outdate the alarm.
 */
class TripReminderReceiver : BroadcastReceiver(), KoinComponent {

    private val scheduler: TripReminderScheduler by inject()

    override fun onReceive(context: Context, intent: Intent) {
        // The alarm's own intent has no action.
        if (intent.action != null && intent.action !in SYSTEM_ACTIONS) return
        val result = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try {
                scheduler.refresh()
            } finally {
                result.finish()
            }
        }
    }

    private companion object {
        val SYSTEM_ACTIONS = setOf(
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
        )
    }
}
