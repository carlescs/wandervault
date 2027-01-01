package cat.company.wandervault.ui.screens

import cat.company.wandervault.domain.model.Activity
import cat.company.wandervault.domain.model.Destination
import java.time.ZoneId

/**
 * UI state for the Itinerary tab on the Trip Detail screen.
 */
data class ItineraryUiState(
    val destinations: List<Destination> = emptyList(),
    val activities: List<Activity> = emptyList(),
    val isLoading: Boolean = true,
    val showAddDestinationDialog: Boolean = false,
    val newDestinationName: String = "",
    /** Position after which a new destination will be inserted; `null` means append at the end. */
    val insertAfterPosition: Int? = null,
    /** Destination awaiting delete confirmation; `null` when no confirmation dialog is shown. */
    val destinationPendingDelete: Destination? = null,
    /** Whether the "Change timezone for group" dialog is shown. */
    val showTimezoneRangeDialog: Boolean = false,
    /** Reorder awaiting confirmation because it removes data; `null` when no dialog is shown. */
    val pendingMove: DestinationSwap? = null,
    /** Timezone given to newly picked date-times. */
    val defaultZoneId: ZoneId = ZoneId.systemDefault(),
) {
    val isAddDestinationFormValid: Boolean
        get() = newDestinationName.isNotBlank()
}

/**
 * A swap of two neighbouring destinations.
 *
 * The first stop has no arrival and the last stop has no departure or onward transport, so moving
 * a stop into one of those places removes the values that no longer apply.
 *
 * @param movingDown The earlier destination, which moves one place later.
 * @param movingUp The later destination, which moves one place earlier.
 * @param becomesFirst Whether [movingUp] becomes the first stop.
 * @param becomesLast Whether [movingDown] becomes the last stop.
 */
data class DestinationSwap(
    val movingDown: Destination,
    val movingUp: Destination,
    val becomesFirst: Boolean,
    val becomesLast: Boolean,
) {
    val losesArrival: Boolean
        get() = becomesFirst && movingUp.arrivalDateTime != null

    val losesDeparture: Boolean
        get() = becomesLast && movingDown.departureDateTime != null

    val losesTransport: Boolean
        get() = becomesLast && !movingDown.transport?.legs.isNullOrEmpty()

    val losesData: Boolean
        get() = losesArrival || losesDeparture || losesTransport
}

/**
 * Describes swapping the destinations at [upperIndex] and the one after it, or returns `null`
 * when there is no such pair.
 */
internal fun destinationSwap(destinations: List<Destination>, upperIndex: Int): DestinationSwap? {
    val movingDown = destinations.getOrNull(upperIndex) ?: return null
    val movingUp = destinations.getOrNull(upperIndex + 1) ?: return null
    return DestinationSwap(
        movingDown = movingDown,
        movingUp = movingUp,
        becomesFirst = upperIndex == 0,
        becomesLast = upperIndex + 1 == destinations.lastIndex,
    )
}
