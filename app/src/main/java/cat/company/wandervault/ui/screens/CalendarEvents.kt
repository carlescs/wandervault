package cat.company.wandervault.ui.screens

import cat.company.wandervault.domain.model.Activity
import cat.company.wandervault.domain.model.Destination
import java.time.ZonedDateTime

/**
 * Something that happens at a set time during a trip, listed below the calendar.
 *
 * @param name The stop for arrivals and departures, or the title of the activity.
 */
internal data class CalendarEvent(
    val kind: Kind,
    val name: String,
    val dateTime: ZonedDateTime,
    val destinationId: Int,
) {
    enum class Kind { ARRIVAL, DEPARTURE, ACTIVITY }
}

/** Lists the arrivals, departures and dated activities of a trip in chronological order. */
internal fun calendarEvents(destinations: List<Destination>, activities: List<Activity>): List<CalendarEvent> {
    val travel = destinations.flatMap { stop ->
        listOfNotNull(
            stop.arrivalDateTime?.let { CalendarEvent(CalendarEvent.Kind.ARRIVAL, stop.name, it, stop.id) },
            stop.departureDateTime?.let { CalendarEvent(CalendarEvent.Kind.DEPARTURE, stop.name, it, stop.id) },
        )
    }
    val planned = activities.mapNotNull { activity ->
        activity.dateTime?.let {
            CalendarEvent(CalendarEvent.Kind.ACTIVITY, activity.title, it, activity.destinationId)
        }
    }
    return (travel + planned).sortedBy { it.dateTime.toInstant() }
}
