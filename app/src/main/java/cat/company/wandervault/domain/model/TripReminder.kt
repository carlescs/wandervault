package cat.company.wandervault.domain.model

import java.time.Duration
import java.time.Instant
import java.time.LocalTime
import java.time.ZonedDateTime

/** How long before a flight departs the traveller is reminded of it. */
private val FLIGHT_LEAD: Duration = Duration.ofHours(3)

/** How long before any other departure the traveller is reminded of it. */
private val DEPARTURE_LEAD: Duration = Duration.ofHours(1)

/** Airlines commonly open online check-in a day before departure. */
private val ONLINE_CHECK_IN_LEAD: Duration = Duration.ofHours(24)

/** How long after arrival a hotel reminder is still useful. */
private val HOTEL_EXPIRY: Duration = Duration.ofHours(6)

/** Local time of day at which the daily trip update is sent. */
private val DAILY_UPDATE_TIME: LocalTime = LocalTime.of(9, 0)

/**
 * A notification tied to one event of a trip.
 *
 * @param triggerAt When the reminder should be shown.
 * @param expiresAt When the reminder stops being useful, e.g. because the phone was off.
 */
sealed class TripReminder {
    abstract val tripId: Int
    abstract val destinationId: Int
    abstract val triggerAt: Instant
    abstract val expiresAt: Instant

    /** The traveller is about to leave [origin]. [leg] is the first one of the journey, if known. */
    data class Departure(
        override val tripId: Int,
        override val destinationId: Int,
        override val triggerAt: Instant,
        val departure: ZonedDateTime,
        val origin: String,
        val nextStop: String?,
        val leg: TransportLeg?,
    ) : TripReminder() {
        override val expiresAt: Instant get() = departure.toInstant()
    }

    /** Online check-in for [flight] is likely to have opened. */
    data class OnlineCheckIn(
        override val tripId: Int,
        override val destinationId: Int,
        override val triggerAt: Instant,
        val departure: ZonedDateTime,
        val origin: String,
        val nextStop: String?,
        val flight: TransportLeg,
    ) : TripReminder() {
        override val expiresAt: Instant get() = departure.toInstant()
    }

    /** The traveller arrives at the stop where they stay in [hotel]. */
    data class HotelCheckIn(
        override val tripId: Int,
        override val destinationId: Int,
        override val triggerAt: Instant,
        val hotel: Hotel,
    ) : TripReminder() {
        override val expiresAt: Instant get() = triggerAt.plus(HOTEL_EXPIRY)
    }
}

/**
 * Whether a time was set along with the date. Picking only a date stores midnight, so an event at
 * exactly midnight counts as having no time.
 */
internal val ZonedDateTime.hasTime: Boolean
    get() = toLocalTime() != LocalTime.MIDNIGHT

/**
 * Builds the reminders for one trip: before each departure, when online check-in opens for the
 * first flight of a journey, and on arrival at a stop with a hotel.
 *
 * Departures without a time only appear in the daily update. Arrivals without one remind of the
 * hotel in the morning. Connections don't get a departure reminder, because the traveller is already on their way.
 *
 * @param destinations The stops of the trip in itinerary order.
 */
internal fun computeTripReminders(destinations: List<Destination>, hotels: List<Hotel>): List<TripReminder> {
    val hotelsByDestination = hotels.associateBy { it.destinationId }
    return destinations.flatMapIndexed { index, destination ->
        val nextStop = destinations.getOrNull(index + 1)?.name
        val legs = destination.transport?.legs.orEmpty().sortedBy { it.position }
        fun departureOf(leg: TransportLeg?): ZonedDateTime? =
            (leg?.departureDateTime ?: destination.departureDateTime.takeIf { leg == legs.firstOrNull() })
                ?.takeIf { it.hasTime }

        val firstLeg = legs.firstOrNull()
        val departure = departureOf(firstLeg)?.let { time ->
            val lead = if (firstLeg?.type == TransportType.FLIGHT) FLIGHT_LEAD else DEPARTURE_LEAD
            TripReminder.Departure(
                tripId = destination.tripId,
                destinationId = destination.id,
                triggerAt = time.toInstant().minus(lead),
                departure = time,
                origin = destination.name,
                nextStop = nextStop,
                leg = firstLeg,
            )
        }
        val firstFlight = legs.firstOrNull { it.type == TransportType.FLIGHT }
        val onlineCheckIn = firstFlight?.let { flight ->
            departureOf(flight)?.let { time ->
                TripReminder.OnlineCheckIn(
                    tripId = destination.tripId,
                    destinationId = destination.id,
                    triggerAt = time.toInstant().minus(ONLINE_CHECK_IN_LEAD),
                    departure = time,
                    origin = destination.name,
                    nextStop = nextStop,
                    flight = flight,
                )
            }
        }
        val hotelCheckIn = hotelsByDestination[destination.id]
            ?.takeIf { it.name.isNotBlank() || it.address.isNotBlank() }
            ?.let { hotel ->
                destination.arrivalDateTime?.let { if (it.hasTime) it else it.with(DAILY_UPDATE_TIME) }?.let { arrival ->
                    TripReminder.HotelCheckIn(destination.tripId, destination.id, arrival.toInstant(), hotel)
                }
            }
        listOfNotNull(hotelCheckIn, onlineCheckIn, departure)
    }
}

/**
 * What to do when reminders are checked.
 *
 * @param due Reminders to show now.
 * @param isDailyUpdateDue Whether the daily trip update has to be sent now.
 * @param nextCheck When to check again.
 */
internal data class ReminderPlan(
    val due: List<TripReminder>,
    val isDailyUpdateDue: Boolean,
    val nextCheck: Instant,
)

/**
 * Plans the check at [now], given that everything up to [lastCheck] was already handled.
 *
 * Reminders whose event is over are skipped, so turning the phone on late doesn't show stale ones.
 */
internal fun planReminders(reminders: List<TripReminder>, lastCheck: Instant, now: ZonedDateTime): ReminderPlan {
    val instant = now.toInstant()
    val todaysUpdate = now.toLocalDate().atTime(DAILY_UPDATE_TIME).atZone(now.zone).toInstant()
    val tomorrowsUpdate = now.toLocalDate().plusDays(1).atTime(DAILY_UPDATE_TIME).atZone(now.zone).toInstant()
    val nextUpdate = if (todaysUpdate.isAfter(instant)) todaysUpdate else tomorrowsUpdate
    val nextReminder = reminders.map { it.triggerAt }.filter { it.isAfter(instant) }.minOrNull()
    return ReminderPlan(
        due = reminders.filter {
            it.triggerAt.isAfter(lastCheck) && !it.triggerAt.isAfter(instant) && it.expiresAt.isAfter(instant)
        },
        isDailyUpdateDue = todaysUpdate.isAfter(lastCheck) && !todaysUpdate.isAfter(instant),
        nextCheck = listOfNotNull(nextReminder, nextUpdate).min(),
    )
}
