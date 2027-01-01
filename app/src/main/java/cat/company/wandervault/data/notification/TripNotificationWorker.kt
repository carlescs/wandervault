package cat.company.wandervault.data.notification

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import cat.company.wandervault.R
import cat.company.wandervault.domain.model.Trip
import cat.company.wandervault.domain.model.activeNotificationNextStep
import cat.company.wandervault.domain.model.computeNextStepDeadline
import cat.company.wandervault.domain.model.hasExpiredNotificationNextStep
import cat.company.wandervault.domain.repository.ActivityRepository
import cat.company.wandervault.domain.repository.AppPreferencesRepository
import cat.company.wandervault.domain.repository.DestinationRepository
import cat.company.wandervault.domain.repository.TripDescriptionRepository
import cat.company.wandervault.domain.repository.TripRepository
import kotlinx.coroutines.flow.first
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit

/**
 * A [CoroutineWorker] that sends the daily update: one notification for each trip that starts within the next [NOTIFY_DAYS_AHEAD] days or is currently ongoing.
 *
 * The notification content is the trip's "What's Next" AI notice when available, falling back to a
 * countdown message. Tapping the notification opens the trip detail screen.
 *
 * [AlarmTripReminderScheduler] decides when it runs.
 */
class TripNotificationWorker(
    private val appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params), KoinComponent {

    private val tripRepository: TripRepository by inject()
    private val appPreferences: AppPreferencesRepository by inject()
    private val destinationRepository: DestinationRepository by inject()
    private val activityRepository: ActivityRepository by inject()
    private val tripDescriptionRepository: TripDescriptionRepository by inject()

    override suspend fun doWork(): Result {
        if (!appPreferences.getNotificationsEnabled()) return Result.success()
        if (!TripNotifications.canPost(appContext)) return Result.success()

        val now = ZonedDateTime.now()
        val today = now.toLocalDate()
        val trips = tripRepository.getTrips().first()

        trips.forEach { trip ->
            val startDate = trip.startDate ?: return@forEach
            val endDate = trip.endDate
            val daysUntilStart = ChronoUnit.DAYS.between(today, startDate)

            val shouldNotify = daysUntilStart in 0..NOTIFY_DAYS_AHEAD ||
                (endDate != null && !today.isAfter(endDate) && !today.isBefore(startDate))

            if (shouldNotify) {
                val contentText = buildNotificationText(trip, daysUntilStart, now)
                sendNotification(trip, contentText)
            }
        }

        return Result.success()
    }

    private fun sendNotification(trip: Trip, contentText: String) = TripNotifications.post(
        context = appContext,
        tag = TripNotifications.TAG_DAILY,
        id = trip.id,
        tripId = trip.id,
        title = trip.title.ifBlank { appContext.getString(R.string.notification_trip_fallback_title) },
        text = contentText,
    )

    /**
     * Resolves the notification body for [trip].
     *
     * Reuses a stored "What's Next" notice while it is still valid, refreshes expired notices
     * from itinerary data when possible, and otherwise falls back to the existing countdown or
     * in-progress strings.
     */
    private suspend fun buildNotificationText(
        trip: Trip,
        daysUntilStart: Long,
        now: ZonedDateTime,
    ): String {
        trip.activeNotificationNextStep(now)?.let { return it }

        if (trip.hasExpiredNotificationNextStep(now)) {
            val refreshedNextStep = refreshExpiredNextStep(trip, now)
            if (!refreshedNextStep.isNullOrBlank()) return refreshedNextStep
        }

        return buildFallbackNotificationText(daysUntilStart)
    }

    /**
     * Attempts to regenerate an expired stored "What's Next" notice for [trip].
     *
     * This loads the trip itinerary and activities, asks the AI repository for a fresh notice,
     * and persists the regenerated text together with its next expiry deadline when successful.
     */
    private suspend fun refreshExpiredNextStep(trip: Trip, now: ZonedDateTime): String? {
        return try {
            val destinations = destinationRepository.getDestinationsForTrip(trip.id).first()
            val activities = activityRepository.getActivitiesForTrip(trip.id).first()
            val refreshedNextStep =
                tripDescriptionRepository.generateWhatsNext(
                    trip = trip,
                    destinations = destinations,
                    now = now,
                    activities = activities,
                )
                    ?.trim()
                    ?.takeIf { it.isNotEmpty() }

            if (refreshedNextStep != null) {
                tripRepository.updateTripWhatsNext(
                    tripId = trip.id,
                    nextStep = refreshedNextStep,
                    nextStepDeadline = computeNextStepDeadline(
                        destinations = destinations,
                        activities = activities,
                        now = now,
                    ),
                )
            }

            refreshedNextStep
        } catch (e: Exception) {
            Log.e(TAG, "Failed to refresh expired notification text for trip ${trip.id}", e)
            null
        }
    }

    /**
     * Builds the non-AI fallback notification body used when there is no valid stored notice and
     * an expired one could not be refreshed.
     */
    private fun buildFallbackNotificationText(daysUntilStart: Long): String {
        return when {
            daysUntilStart == 0L -> appContext.getString(R.string.notification_trip_starts_today)
            daysUntilStart == 1L -> appContext.getString(R.string.notification_trip_starts_tomorrow)
            daysUntilStart > 1L -> appContext.resources.getQuantityString(
                R.plurals.notification_trip_starts_in_days,
                daysUntilStart.toInt(),
                daysUntilStart.toInt(),
            )
            else -> appContext.getString(R.string.notification_trip_in_progress)
        }
    }

    companion object {
        private const val TAG = "TripNotificationWorker"

        /** Number of days ahead of the trip start to start sending notifications. */
        private const val NOTIFY_DAYS_AHEAD = 7L

        private const val WORK_NAME = "trip_daily_update"

        /** Name of the once-a-day work that earlier versions of the app scheduled. */
        private const val LEGACY_WORK_NAME = "trip_notification_check"

        /** Sends the daily update now. Runs as work because refreshing a notice can take a while. */
        fun enqueue(context: Context) {
            WorkManager.getInstance(context).enqueueUniqueWork(
                WORK_NAME,
                ExistingWorkPolicy.KEEP,
                OneTimeWorkRequestBuilder<TripNotificationWorker>().build(),
            )
        }

        /** Removes the once-a-day work of earlier versions, which ran at no set time. */
        fun cancelLegacySchedule(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(LEGACY_WORK_NAME)
        }
    }
}
