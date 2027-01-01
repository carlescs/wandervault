package cat.company.wandervault.ui.screens

import cat.company.wandervault.domain.model.Trip

/** Which trips the home screen lists. */
enum class TripFilter {
    /** Every trip that isn't archived. */
    ALL,

    /** Trips marked as favorites that aren't archived. */
    FAVORITES,

    /** Archived trips only. */
    ARCHIVED,
}

/**
 * UI state for the home screen.
 *
 * @param trips The trips that match [filter].
 * @param isLoading `true` until the first list of trips has been loaded.
 * @param editForm The values in the edit dialog, or `null` when it is closed.
 */
data class HomeUiState(
    val trips: List<Trip> = emptyList(),
    val filter: TripFilter = TripFilter.ALL,
    val isLoading: Boolean = true,
    val showAddTripDialog: Boolean = false,
    val addTripTitle: String = "",
    val addTripImageUri: String? = null,
    val addTripTimezone: String? = null,
    val editForm: TripEditForm? = null,
    val tripToDelete: Trip? = null,
) {
    val isAddTripFormValid: Boolean
        get() = addTripTitle.isNotBlank()
}

/** A trip that was just archived or unarchived, which the user can still undo. */
data class ArchiveChange(val tripId: Int, val isArchived: Boolean)
