package cat.company.wandervault.data.notification

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.content.edit
import cat.company.wandervault.R
import cat.company.wandervault.domain.model.TransportLeg
import cat.company.wandervault.domain.model.TripReminder
import cat.company.wandervault.domain.model.computeTripReminders
import cat.company.wandervault.domain.model.planReminders
import cat.company.wandervault.domain.repository.AppPreferencesRepository
import cat.company.wandervault.domain.repository.DestinationRepository
import cat.company.wandervault.domain.repository.HotelRepository
import cat.company.wandervault.domain.repository.TripReminderScheduler
import cat.company.wandervault.domain.repository.TripRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Instant
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/**
 * [TripReminderScheduler] that keeps a single alarm set for the next reminder.
 *
 * The alarm is inexact but also fires while the device is idle: Android may deliver it somewhat
 * late, and the app needs no special permission. WorkManager isn't used for the timing because
 * idle devices can hold its work back for hours.
 */
internal class AlarmTripReminderScheduler(
    private val context: Context,
    private val preferences: AppPreferencesRepository,
    private val tripRepository: TripRepository,
    private val destinationRepository: DestinationRepository,
    private val hotelRepository: HotelRepository,
) : TripReminderScheduler {

    private val mutex = Mutex()
    private val checkStore = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    /** Calls [refresh] now and whenever the reminders change, for as long as [scope] is active. */
    @OptIn(FlowPreview::class)
    fun start(scope: CoroutineScope) {
        scope.launch {
            reminders()
                .distinctUntilChanged()
                .debounce(CHANGE_DEBOUNCE_MS)
                .catch { Log.e(TAG, "Stopped watching trips for reminder changes", it) }
                .collect { refresh() }
        }
    }

    override suspend fun refresh() {
        mutex.withLock {
            try {
                check()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Failed to update trip reminders", e)
            }
        }
    }

    private suspend fun check() {
        TripNotificationWorker.cancelLegacySchedule(context)
        val isEnabled = preferences.getNotificationsEnabled()
        if (!isEnabled || !TripNotifications.canPost(context)) {
            alarmManager().cancel(alarmIntent())
            // Start afresh when reminders are turned on again, without catching up on old ones.
            checkStore.edit { remove(KEY_LAST_CHECK) }
            if (!isEnabled) TripNotifications.dismissAll(context)
            return
        }

        val now = ZonedDateTime.now()
        // The stored time can be in the future if the device's clock was moved back.
        val lastCheck = checkStore.getLong(KEY_LAST_CHECK, Long.MAX_VALUE)
            .coerceAtMost(now.toInstant().toEpochMilli())
        val plan = planReminders(reminders().first(), Instant.ofEpochMilli(lastCheck), now)

        // Set the next alarm first, so a failure below can't stop later reminders.
        alarmManager().setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, plan.nextCheck.toEpochMilli(), alarmIntent())
        checkStore.edit { putLong(KEY_LAST_CHECK, now.toInstant().toEpochMilli()) }
        plan.due.forEach(::show)
        if (plan.isDailyUpdateDue) TripNotificationWorker.enqueue(context)
    }

    /** Emits the reminders of every trip that isn't archived. */
    @OptIn(ExperimentalCoroutinesApi::class)
    private fun reminders(): Flow<List<TripReminder>> = tripRepository.getTrips()
        .flatMapLatest { trips -> trips.map { remindersForTrip(it.id) }.combined() }

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun remindersForTrip(tripId: Int): Flow<List<TripReminder>> =
        destinationRepository.getDestinationsForTrip(tripId).flatMapLatest { destinations ->
            combine(
                flowOf(destinations),
                destinations.map { hotelRepository.getHotelForDestination(it.id) }.combinedItems(),
            ) { stops, hotels -> computeTripReminders(stops, hotels.filterNotNull()) }
        }

    private fun show(reminder: TripReminder) {
        val (kind, title, text) = when (reminder) {
            is TripReminder.Departure -> Triple(
                "departure",
                journeyTitle(reminder.origin, reminder.nextStop),
                listOfNotNull(
                    context.getString(R.string.notification_departure_time, reminder.departure.formatted(TIME)),
                    reminder.leg?.bookingDetails(),
                ).joinToString(SEPARATOR),
            )
            is TripReminder.OnlineCheckIn -> Triple(
                "online_check_in",
                context.getString(R.string.notification_online_check_in_title),
                listOfNotNull(
                    journeyTitle(reminder.origin, reminder.nextStop),
                    reminder.departure.formatted(DATE_TIME),
                    reminder.flight.bookingDetails(),
                ).joinToString(SEPARATOR),
            )
            is TripReminder.HotelCheckIn -> Triple(
                "hotel",
                context.getString(
                    R.string.notification_hotel_title,
                    reminder.hotel.name.ifBlank { reminder.hotel.address },
                ),
                listOfNotNull(
                    reminder.hotel.address.takeIf { it.isNotBlank() && reminder.hotel.name.isNotBlank() },
                    reminder.hotel.reservationNumber.takeIf { it.isNotBlank() }?.let(::reference),
                ).joinToString(SEPARATOR).ifEmpty { context.getString(R.string.notification_hotel_text) },
            )
        }
        TripNotifications.post(
            context = context,
            tag = TripNotifications.eventTag(kind),
            id = reminder.destinationId,
            tripId = reminder.tripId,
            title = title,
            text = text,
        )
    }

    private fun journeyTitle(origin: String, nextStop: String?): String =
        if (nextStop != null) {
            context.getString(R.string.notification_journey, origin, nextStop)
        } else {
            context.getString(R.string.trip_detail_next_up_depart, origin)
        }

    private fun TransportLeg.bookingDetails(): String? = listOfNotNull(
        listOfNotNull(company, flightNumber).filter { it.isNotBlank() }.joinToString(" ").ifEmpty { null },
        reservationConfirmationNumber?.takeIf { it.isNotBlank() }?.let(::reference),
    ).joinToString(SEPARATOR).ifEmpty { null }

    private fun reference(number: String) = context.getString(R.string.documents_analyze_ref, number)

    private fun ZonedDateTime.formatted(style: DateTimeFormatter): String =
        format(style.withLocale(context.resources.configuration.locales[0]))

    private fun alarmManager() = context.getSystemService(AlarmManager::class.java)

    private fun alarmIntent(): PendingIntent = PendingIntent.getBroadcast(
        context,
        0,
        Intent(context, TripReminderReceiver::class.java),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    private companion object {
        const val TAG = "TripReminderScheduler"
        const val PREFS_NAME = "trip_reminders"
        const val KEY_LAST_CHECK = "last_check"
        const val CHANGE_DEBOUNCE_MS = 1_000L
        const val SEPARATOR = " · "
        val TIME: DateTimeFormatter = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)
        val DATE_TIME: DateTimeFormatter = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
    }
}

/** Like [combine], but emits an empty list when there are no flows instead of nothing. */
private inline fun <reified T> List<Flow<T>>.combinedItems(): Flow<List<T>> =
    if (isEmpty()) flowOf(emptyList()) else combine(this) { it.toList() }

private fun <T> List<Flow<List<T>>>.combined(): Flow<List<T>> =
    if (isEmpty()) flowOf(emptyList()) else combine(this) { it.toList().flatten() }
