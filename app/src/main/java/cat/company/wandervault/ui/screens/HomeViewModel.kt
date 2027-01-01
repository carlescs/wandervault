package cat.company.wandervault.ui.screens

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import cat.company.wandervault.domain.model.Trip
import cat.company.wandervault.domain.usecase.ArchiveTripUseCase
import cat.company.wandervault.domain.usecase.CopyImageToInternalStorageUseCase
import cat.company.wandervault.domain.usecase.DeleteTripUseCase
import cat.company.wandervault.domain.usecase.EditTripUseCase
import cat.company.wandervault.domain.usecase.GetArchivedTripsUseCase
import cat.company.wandervault.domain.usecase.GetFavoriteTripsUseCase
import cat.company.wandervault.domain.usecase.GetTripsUseCase
import cat.company.wandervault.domain.usecase.SaveTripUseCase
import cat.company.wandervault.domain.usecase.ToggleFavoriteTripUseCase
import cat.company.wandervault.domain.usecase.UnarchiveTripUseCase
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * ViewModel for the home screen: lists trips for the selected [TripFilter] and handles creating,
 * editing, archiving, favoriting and deleting them.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModel(
    private val getTrips: GetTripsUseCase,
    private val getFavoriteTrips: GetFavoriteTripsUseCase,
    private val getArchivedTrips: GetArchivedTripsUseCase,
    private val saveTrip: SaveTripUseCase,
    private val editTrip: EditTripUseCase,
    private val copyImage: CopyImageToInternalStorageUseCase,
    private val deleteTrip: DeleteTripUseCase,
    private val toggleFavorite: ToggleFavoriteTripUseCase,
    private val archiveTrip: ArchiveTripUseCase,
    private val unarchiveTrip: UnarchiveTripUseCase,
) : ViewModel() {

    private val _uiState = MutableStateFlow(HomeUiState())
    val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()

    private val _archiveUndoEvents = Channel<ArchiveChange>(Channel.UNLIMITED)
    val archiveUndoEvents: Flow<ArchiveChange> = _archiveUndoEvents.receiveAsFlow()

    private val _tripCreatedEvents = Channel<Int>(Channel.UNLIMITED)

    /** Emits the ID of each newly created trip, so the screen can open it. */
    val tripCreatedEvents: Flow<Int> = _tripCreatedEvents.receiveAsFlow()

    private val selectedFilter = MutableStateFlow(TripFilter.ALL)

    init {
        viewModelScope.launch {
            selectedFilter
                // The filter is emitted together with its trips so the two never disagree.
                .flatMapLatest { filter -> tripsFor(filter).map { trips -> filter to trips } }
                .collect { (filter, trips) ->
                    _uiState.update { it.copy(filter = filter, trips = trips, isLoading = false) }
                }
        }
    }

    private fun tripsFor(filter: TripFilter): Flow<List<Trip>> = when (filter) {
        TripFilter.ALL -> getTrips()
        TripFilter.FAVORITES -> getFavoriteTrips()
        TripFilter.ARCHIVED -> getArchivedTrips()
    }

    fun onFilterChange(filter: TripFilter) {
        selectedFilter.value = filter
    }

    fun onAddTripClick() {
        _uiState.update { it.copy(showAddTripDialog = true) }
    }

    fun onDismissAddTripDialog() {
        _uiState.update {
            it.copy(
                showAddTripDialog = false,
                addTripTitle = "",
                addTripImageUri = null,
                addTripTimezone = null,
            )
        }
    }

    fun onAddTripTitleChange(title: String) {
        _uiState.update { it.copy(addTripTitle = title) }
    }

    fun onAddTripTimezoneChange(timezone: String?) {
        _uiState.update { it.copy(addTripTimezone = timezone) }
    }

    fun onAddTripImageUriChange(uri: String?) {
        _uiState.update { it.copy(addTripImageUri = uri) }
    }

    fun onSaveTrip() {
        val state = _uiState.value
        if (!state.isAddTripFormValid) return

        // Close the dialog first so a second tap on Save can't create the trip twice.
        onDismissAddTripDialog()
        viewModelScope.launch {
            val tripId = saveTrip(
                Trip(
                    id = 0,
                    title = state.addTripTitle,
                    imageUri = persistImageUri(state.addTripImageUri),
                    defaultTimezone = state.addTripTimezone,
                ),
            )
            // Show the full list on return, since the new trip isn't a favorite or archived.
            onFilterChange(TripFilter.ALL)
            _tripCreatedEvents.send(tripId)
        }
    }

    fun onEditTripClick(trip: Trip) {
        _uiState.update { it.copy(editForm = TripEditForm(trip)) }
    }

    fun onEditFormChange(form: TripEditForm) {
        _uiState.update { it.copy(editForm = form) }
    }

    fun onDismissEditTripDialog() {
        _uiState.update { it.copy(editForm = null) }
    }

    fun onUpdateTrip() {
        val form = _uiState.value.editForm?.takeIf { it.isValid } ?: return
        onDismissEditTripDialog()
        viewModelScope.launch {
            editTrip(form.tripId, form.title, form.imageUri, form.timezone)
        }
    }

    private suspend fun persistImageUri(uri: String?): String? =
        if (uri != null && uri.startsWith("content://")) copyImage(uri) else uri

    fun onDeleteTripClick(trip: Trip) {
        _uiState.update { it.copy(tripToDelete = trip) }
    }

    fun onDismissDeleteTripDialog() {
        _uiState.update { it.copy(tripToDelete = null) }
    }

    fun onConfirmDeleteTrip() {
        val trip = _uiState.value.tripToDelete ?: return
        _uiState.update { it.copy(tripToDelete = null) }
        viewModelScope.launch {
            try {
                deleteTrip(trip)
            } catch (e: Exception) {
                // Trip deletion failed; physical files are preserved to maintain consistency.
                Log.e(TAG, "Failed to delete trip", e)
            }
        }
    }

    fun onToggleFavorite(trip: Trip) {
        viewModelScope.launch {
            toggleFavorite(trip.id)
        }
    }

    /** Archives [trip], or unarchives it if it is already archived. */
    fun onToggleArchived(trip: Trip) {
        viewModelScope.launch {
            val change = ArchiveChange(trip.id, isArchived = !trip.isArchived)
            setArchived(change.tripId, change.isArchived)
            _archiveUndoEvents.send(change)
        }
    }

    fun onUndoArchiveChange(change: ArchiveChange) {
        viewModelScope.launch {
            setArchived(change.tripId, !change.isArchived)
        }
    }

    private suspend fun setArchived(tripId: Int, isArchived: Boolean) {
        if (isArchived) archiveTrip(tripId) else unarchiveTrip(tripId)
    }

    override fun onCleared() {
        super.onCleared()
        _archiveUndoEvents.close()
        _tripCreatedEvents.close()
    }

    companion object {
        private const val TAG = "HomeViewModel"
    }
}
