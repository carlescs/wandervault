package cat.company.wandervault.domain.model

import java.time.LocalDate

/**
 * Order for lists of trips: ongoing and upcoming trips first (soonest first), then trips without
 * dates, then past trips (most recent first).
 */
internal fun tripListOrder(today: LocalDate): Comparator<Trip> = Comparator { a, b ->
    val group = a.listGroup(today).compareTo(b.listGroup(today))
    val date = if (a.listGroup(today) == TripListGroup.PAST) {
        compareValues(b.endDate, a.endDate)
    } else {
        compareValues(a.startDate, b.startDate)
    }
    when {
        group != 0 -> group
        date != 0 -> date
        else -> a.id.compareTo(b.id)
    }
}

private enum class TripListGroup { CURRENT, UNDATED, PAST }

private fun Trip.listGroup(today: LocalDate): TripListGroup {
    val end = endDate ?: startDate ?: return TripListGroup.UNDATED
    return if (end.isBefore(today)) TripListGroup.PAST else TripListGroup.CURRENT
}
