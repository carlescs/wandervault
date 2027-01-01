package cat.company.wandervault.ui.screens

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import cat.company.wandervault.domain.model.Destination
import cat.company.wandervault.domain.usecase.DeleteDestinationUseCase
import cat.company.wandervault.domain.usecase.DeleteTransportUseCase
import cat.company.wandervault.domain.usecase.GetActivitiesForTripUseCase
import cat.company.wandervault.domain.usecase.GetDefaultZoneIdUseCase
import cat.company.wandervault.domain.usecase.GetDestinationsForTripUseCase
import cat.company.wandervault.domain.usecase.SaveDestinationUseCase
import cat.company.wandervault.domain.usecase.UpdateDestinationUseCase
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * ViewModel for the Itinerary tab on the Trip Detail screen.
 *
 * Manages the ordered list of [Destination]s for a given trip and exposes
 * actions to add, update, and delete destinations and their transport legs.
 *
 * @param tripId The ID of the trip whose itinerary is displayed.
 * @param getDestinationsForTrip Use-case that returns a live list of destinations.
 * @param saveDestination Use-case that persists a new destination.
 * @param updateDestination Use-case that updates an existing destination.
 * @param deleteDestination Use-case that removes a destination.
 * @param deleteTransport Use-case that removes a transport (and all its legs via CASCADE).
 * @param getDefaultZoneId Use-case that resolves the timezone for newly picked date-times.
 * @param getActivitiesForTrip Use-case that returns the activities shown in the calendar.
 */
class ItineraryViewModel(
    private val tripId: Int,
    private val getDestinationsForTrip: GetDestinationsForTripUseCase,
    private val saveDestination: SaveDestinationUseCase,
    private val updateDestination: UpdateDestinationUseCase,
    private val deleteDestination: DeleteDestinationUseCase,
    private val deleteTransport: DeleteTransportUseCase,
    private val getDefaultZoneId: GetDefaultZoneIdUseCase,
    private val getActivitiesForTrip: GetActivitiesForTripUseCase,
) : ViewModel() {

    private val _uiState = MutableStateFlow(ItineraryUiState())
    val uiState: StateFlow<ItineraryUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            getDestinationsForTrip(tripId).collect { destinations ->
                _uiState.update { it.copy(destinations = destinations, isLoading = false) }
            }
        }
        viewModelScope.launch {
            getActivitiesForTrip(tripId).collect { activities ->
                _uiState.update { it.copy(activities = activities) }
            }
        }
        viewModelScope.launch {
            getDefaultZoneId(tripId).collect { zoneId ->
                _uiState.update { it.copy(defaultZoneId = zoneId) }
            }
        }
    }

    fun onAddDestinationClick(insertAfterPosition: Int? = null) {
        _uiState.update { it.copy(showAddDestinationDialog = true, insertAfterPosition = insertAfterPosition) }
    }

    fun onDismissAddDestinationDialog() {
        _uiState.update { it.copy(showAddDestinationDialog = false, newDestinationName = "", insertAfterPosition = null) }
    }

    fun onNewDestinationNameChange(name: String) {
        _uiState.update { it.copy(newDestinationName = name) }
    }

    fun onSaveDestination() {
        val state = _uiState.value
        if (!state.isAddDestinationFormValid) return
        viewModelScope.launch {
            val insertPos = if (state.insertAfterPosition == null) {
                state.destinations.maxOfOrNull { it.position }?.plus(1) ?: 0
            } else {
                state.insertAfterPosition + 1
            }
            // Shift existing destinations at or after the insertion point to make room.
            state.destinations
                .filter { it.position >= insertPos }
                .map { dest -> async { updateDestination(dest.copy(position = dest.position + 1)) } }
                .awaitAll()
            saveDestination(
                Destination(
                    tripId = tripId,
                    name = state.newDestinationName.trim(),
                    position = insertPos,
                ),
            )
            onDismissAddDestinationDialog()
        }
    }

    fun onUpdateArrivalDateTime(destination: Destination, arrivalDateTime: ZonedDateTime?) {
        viewModelScope.launch {
            updateDestination(destination.copy(arrivalDateTime = arrivalDateTime))
        }
    }

    fun onUpdateDepartureDateTime(destination: Destination, departureDateTime: ZonedDateTime?) {
        viewModelScope.launch {
            updateDestination(destination.copy(departureDateTime = departureDateTime))
        }
    }

    fun onUpdateTransport(destination: Destination) {
        viewModelScope.launch {
            destination.transport?.let { deleteTransport(it) }
        }
    }

    fun onShowTimezoneRangeDialog() {
        _uiState.update { it.copy(showTimezoneRangeDialog = true) }
    }

    fun onDismissTimezoneRangeDialog() {
        _uiState.update { it.copy(showTimezoneRangeDialog = false) }
    }

    /**
     * Applies [zoneId] to the arrival and departure date-times of every destination whose
     * index (0-based, sorted by position) falls in [fromIndex]..[toIndex].
     *
     * The local date and time are preserved; only the zone offset changes
     * ([ZonedDateTime.withZoneSameLocal]).
     *
     * @param fromIndex Inclusive start index of the destination range.
     * @param toIndex   Inclusive end index of the destination range.
     * @param zoneId    IANA zone ID to apply, or `null` to use the device default.
     */
    fun onApplyTimezoneToRange(fromIndex: Int, toIndex: Int, zoneId: String?) {
        val zone = if (zoneId != null) ZoneId.of(zoneId) else ZoneId.systemDefault()
        val sorted = _uiState.value.destinations.sortedBy { it.position }
        val start = fromIndex.coerceIn(0, sorted.size)
        val end = (toIndex + 1).coerceIn(0, sorted.size)
        if (start >= end) return
        val range = sorted.subList(start, end)
        viewModelScope.launch {
            range.map { dest ->
                async {
                    val newArrival = dest.arrivalDateTime?.withZoneSameLocal(zone)
                    val newDeparture = dest.departureDateTime?.withZoneSameLocal(zone)
                    if (newArrival != dest.arrivalDateTime || newDeparture != dest.departureDateTime) {
                        updateDestination(dest.copy(arrivalDateTime = newArrival, departureDateTime = newDeparture))
                    }
                }
            }.awaitAll()
        }
    }

    fun onMoveDestinationUp(destination: Destination) = requestMove(destination, indexOffset = -1)

    fun onMoveDestinationDown(destination: Destination) = requestMove(destination, indexOffset = 1)

    fun onDismissMoveDialog() {
        _uiState.update { it.copy(pendingMove = null) }
    }

    fun onConfirmMove() {
        val move = _uiState.value.pendingMove ?: return
        _uiState.update { it.copy(pendingMove = null) }
        applyMove(move)
    }

    /**
     * Swaps [destination] with its neighbour at [indexOffset], first asking for confirmation when
     * the new order would remove dates or transport.
     */
    private fun requestMove(destination: Destination, indexOffset: Int) {
        val destinations = _uiState.value.destinations
        val index = destinations.indexOfFirst { it.id == destination.id }
        if (index == -1) return
        val move = destinationSwap(destinations, minOf(index, index + indexOffset)) ?: return
        if (move.losesData) {
            _uiState.update { it.copy(pendingMove = move) }
        } else {
            applyMove(move)
        }
    }

    private fun applyMove(move: DestinationSwap) {
        viewModelScope.launch {
            awaitAll(
                async {
                    updateDestination(
                        move.movingDown.copy(
                            position = move.movingUp.position,
                            departureDateTime = if (move.becomesLast) null else move.movingDown.departureDateTime,
                        ),
                    )
                    if (move.becomesLast) move.movingDown.transport?.let { deleteTransport(it) }
                },
                async {
                    updateDestination(
                        move.movingUp.copy(
                            position = move.movingDown.position,
                            arrivalDateTime = if (move.becomesFirst) null else move.movingUp.arrivalDateTime,
                        ),
                    )
                },
            )
        }
    }

    fun onDeleteDestination(destination: Destination) {
        _uiState.update { it.copy(destinationPendingDelete = destination) }
    }

    fun onDismissDeleteDestinationDialog() {
        _uiState.update { it.copy(destinationPendingDelete = null) }
    }

    fun onConfirmDeleteDestination() {
        val destination = _uiState.value.destinationPendingDelete ?: return
        _uiState.update { it.copy(destinationPendingDelete = null) }
        viewModelScope.launch {
            // Capture remaining list inside the coroutine (before the delete) to ensure
            // we're working with the latest state.
            val remaining = _uiState.value.destinations
                .filter { it.id != destination.id }
                .sortedBy { it.position }
            // The foreign key CASCADE on TransportEntity ensures the transport for the
            // deleted destination is removed automatically.
            deleteDestination(destination)
            // Re-sequence positions and clear date-times that no longer apply to the
            // new first (no arrival) and new last (no departure/transport) destinations.
            // Updates are issued in parallel to avoid partially-visible intermediate states.
            remaining.mapIndexedNotNull { index, dest ->
                val isNowFirst = index == 0
                val isNowLast = index == remaining.lastIndex
                val needsReindex = dest.position != index
                val needsArrivalClear = isNowFirst && dest.arrivalDateTime != null
                val needsDepartureClear = isNowLast && dest.departureDateTime != null
                val needsTransportDelete = isNowLast && dest.transport != null
                if (needsReindex || needsArrivalClear || needsDepartureClear || needsTransportDelete) {
                    index to dest
                } else null
            }.map { (index, dest) ->
                async {
                    val isNowFirst = index == 0
                    val isNowLast = index == remaining.lastIndex
                    updateDestination(
                        dest.copy(
                            position = index,
                            arrivalDateTime = if (isNowFirst) null else dest.arrivalDateTime,
                            departureDateTime = if (isNowLast) null else dest.departureDateTime,
                        ),
                    )
                    if (isNowLast) dest.transport?.let { deleteTransport(it) }
                }
            }.awaitAll()
        }
    }
}
