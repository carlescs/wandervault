package cat.company.wandervault.ui.screens

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import cat.company.wandervault.domain.model.Activity
import cat.company.wandervault.domain.model.Destination
import cat.company.wandervault.domain.model.Trip
import cat.company.wandervault.domain.model.computeNextStepDeadline
import cat.company.wandervault.domain.usecase.ArchiveTripUseCase
import cat.company.wandervault.domain.usecase.DeleteTripUseCase
import cat.company.wandervault.domain.usecase.EditTripUseCase
import cat.company.wandervault.domain.usecase.GenerateTripDescriptionUseCase
import cat.company.wandervault.domain.usecase.GenerateWhatsNextUseCase
import cat.company.wandervault.domain.usecase.GetActivitiesForTripUseCase
import cat.company.wandervault.domain.usecase.GetDestinationsForTripUseCase
import cat.company.wandervault.domain.usecase.GetDocumentByIdUseCase
import cat.company.wandervault.domain.usecase.GetTripUseCase
import cat.company.wandervault.domain.usecase.SaveTripDescriptionUseCase
import cat.company.wandervault.domain.usecase.SaveTripWhatsNextUseCase
import cat.company.wandervault.domain.usecase.ToggleFavoriteTripUseCase
import cat.company.wandervault.domain.usecase.UnarchiveTripUseCase
import java.time.ZonedDateTime
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * ViewModel for the Trip Detail screen.
 *
 * @param tripId The ID of the trip to display.
 * @param getTripUseCase Use-case that fetches a single trip by ID.
 * @param getDestinationsForTripUseCase Use-case that returns the ordered destinations for the trip.
 * @param generateTripDescriptionUseCase Use-case that generates a short AI description of the trip.
 * @param saveTripDescriptionUseCase Use-case that persists the AI description (or clears it).
 * @param generateWhatsNextUseCase Use-case that generates the "what's next" notice for the trip.
 * @param saveTripWhatsNextUseCase Use-case that persists the "what's next" notice and its deadline.
 * @param getActivitiesForTripUseCase Use-case that returns all activities for the trip's
 *   destinations; included in the "what's next" generation so the AI can factor in
 *   scheduled activities.
 * @param getDocumentById Use-case that resolves a [cat.company.wandervault.domain.model.TripDocument]
 *   by its ID; used to look up the name of the source document linked to the AI description.
 * @param editTrip Use-case that saves changes from the edit dialog.
 * @param toggleFavorite Use-case that marks or unmarks the trip as a favorite.
 * @param archiveTrip Use-case that archives the trip.
 * @param unarchiveTrip Use-case that moves the trip back out of the archive.
 * @param deleteTrip Use-case that permanently deletes the trip.
 */
class TripDetailViewModel(
    private val tripId: Int,
    private val getTripUseCase: GetTripUseCase,
    private val getDestinationsForTripUseCase: GetDestinationsForTripUseCase,
    private val generateTripDescriptionUseCase: GenerateTripDescriptionUseCase,
    private val saveTripDescriptionUseCase: SaveTripDescriptionUseCase,
    private val generateWhatsNextUseCase: GenerateWhatsNextUseCase,
    private val saveTripWhatsNextUseCase: SaveTripWhatsNextUseCase,
    private val getActivitiesForTripUseCase: GetActivitiesForTripUseCase,
    private val getDocumentById: GetDocumentByIdUseCase,
    private val editTrip: EditTripUseCase,
    private val toggleFavorite: ToggleFavoriteTripUseCase,
    private val archiveTrip: ArchiveTripUseCase,
    private val unarchiveTrip: UnarchiveTripUseCase,
    private val deleteTrip: DeleteTripUseCase,
) : ViewModel() {

    private val _uiState = MutableStateFlow<TripDetailUiState>(TripDetailUiState.Loading)
    val uiState: StateFlow<TripDetailUiState> = _uiState.asStateFlow()

    private val _dialogState = MutableStateFlow(TripDetailDialogState())

    /** Which trip-level dialogs (edit, delete) are open. */
    val dialogState: StateFlow<TripDetailDialogState> = _dialogState.asStateFlow()

    private val _events = Channel<TripDetailEvent>(Channel.UNLIMITED)
    val events: Flow<TripDetailEvent> = _events.receiveAsFlow()

    /** `true` while the trip is being deleted, when its disappearance is expected and not an error. */
    private var isDeleting = false

    /** Cached trip used for on-demand generation/deletion triggered by the user. */
    private var lastTrip: Trip? = null

    /** Cached destinations used for on-demand re-generation triggered by the user. */
    private var lastDestinations: List<Destination> = emptyList()

    /** Cached activities used for on-demand re-generation triggered by the user. */
    private var lastActivities: List<Activity> = emptyList()

    /**
     * Tracks on-device AI availability.
     * Initialised to `false` (fail-closed) and updated once in [init] after checking the model.
     * Drives whether the AI description section is shown when no description is stored.
     */
    private val _isAiAvailable = MutableStateFlow(false)

    /**
     * The itinerary key (trip without nextStep/nextStepDeadline, plus destinations) for which the
     * most recent "what's next" generation was started, or which was initialised from the persisted
     * DB value on first load.  `null` until the first generation is triggered or a persisted notice
     * is loaded.
     *
     * Used to detect when the trip/destinations inputs have changed so that the notice can be
     * invalidated and re-generated automatically, avoiding stale results after itinerary edits.
     * [nextStep] and [nextStepDeadline] are excluded from the comparison so that saving the
     * generated notice back to the DB does not falsely trigger re-generation.
     */
    private var whatsNextGeneratedForInputs: Triple<Trip, List<Destination>, List<Activity>>? = null

    init {
        // Check AI availability upfront so the description section is hidden proactively
        // on devices that do not support Gemini Nano, without requiring a generate attempt.
        viewModelScope.launch {
            val available = try {
                generateTripDescriptionUseCase.isAvailable()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "AI availability check failed; assuming unavailable", e)
                false
            }
            _isAiAvailable.value = available
        }

        viewModelScope.launch {
            combine(
                getTripUseCase(tripId),
                getDestinationsForTripUseCase(tripId),
                getActivitiesForTripUseCase(tripId),
                _isAiAvailable,
            ) { trip, destinations, activities, aiAvailable ->
                WhatsNextInputs(trip, destinations, activities, aiAvailable)
            }
                .collect { (trip, destinations, activities, aiAvailable) ->
                    if (trip == null) {
                        if (isDeleting) return@collect
                        _uiState.value = TripDetailUiState.Error
                        return@collect
                    }
                    lastTrip = trip
                    lastDestinations = destinations
                    lastActivities = activities
                    // Only preserve the in-memory state while generation is actively in progress,
                    // so DB remains the source of truth for all other states.
                    val currentDescription =
                        (_uiState.value as? TripDetailUiState.Success)?.descriptionState
                    val persistedDescription = when {
                        trip.aiDescription != null -> {
                            val sourceDocName = trip.aiDescriptionSourceDocumentId?.let { docId ->
                                getDocumentById(docId).first()?.name
                            }
                            DescriptionState.Available(
                                text = trip.aiDescription,
                                sourceDocumentId = trip.aiDescriptionSourceDocumentId,
                                sourceDocumentName = sourceDocName,
                            )
                        }
                        !aiAvailable -> DescriptionState.Unavailable
                        else -> DescriptionState.None
                    }
                    // Only preserve Loading to avoid a flicker while generation is in progress;
                    // for all other states the DB value is the source of truth.
                    val descriptionState = if (currentDescription is DescriptionState.Loading) {
                        currentDescription
                    } else {
                        persistedDescription
                    }

                    val currentWhatsNext =
                        (_uiState.value as? TripDetailUiState.Success)?.whatsNextState

                    // Determine the effective persisted state for this emission.
                    val now = ZonedDateTime.now()
                    val isDeadlinePassed =
                        trip.nextStepDeadline?.let { !it.isAfter(now) } ?: false
                    val persistedWhatsNext: WhatsNextState = when {
                        trip.nextStep != null && !isDeadlinePassed ->
                            WhatsNextState.Available(trip.nextStep)
                        else -> WhatsNextState.None
                    }

                    // On the very first load, seed the inputs key from the DB so we don't
                    // immediately re-generate a notice that is still valid.
                    val itineraryKey = trip.itineraryKey()
                    if (whatsNextGeneratedForInputs == null &&
                        persistedWhatsNext is WhatsNextState.Available
                    ) {
                        whatsNextGeneratedForInputs = Triple(itineraryKey, destinations, activities)
                    }

                    val inputsMatchLastGenerated =
                        whatsNextGeneratedForInputs?.let { (t, d, a) ->
                            t == itineraryKey && d == destinations && a == activities
                        } ?: false

                    val whatsNextState = when {
                        currentWhatsNext is WhatsNextState.Loading -> currentWhatsNext
                        // Show a valid persisted notice regardless of AI availability.
                        // Only mark as Unavailable when there is nothing stored to display.
                        !aiAvailable && persistedWhatsNext is WhatsNextState.Available ->
                            persistedWhatsNext
                        !aiAvailable -> WhatsNextState.Unavailable
                        // Preserve in-progress or just-generated state when inputs are unchanged.
                        inputsMatchLastGenerated -> currentWhatsNext ?: persistedWhatsNext
                        // Inputs changed: reset to None so auto-generation is triggered.
                        else -> WhatsNextState.None
                    }

                    _uiState.value = TripDetailUiState.Success(
                        trip = trip,
                        descriptionState = descriptionState,
                        whatsNextState = whatsNextState,
                        upcomingEvents = computeUpcomingEvents(destinations, now),
                        isAiAvailable = aiAvailable,
                    )

                    // Trigger generation whenever the state is None and AI is available –
                    // this covers first load (no stored notice), overdue deadlines, and
                    // subsequent input changes.
                    if (aiAvailable && whatsNextState is WhatsNextState.None) {
                        generateWhatsNext(trip, destinations, activities)
                    }
                }
        }
    }

    /**
     * Triggers AI description generation, replacing the current description state.
     *
     * No-op if generation is already in progress.
     */
    fun regenerateDescription() {
        val current = _uiState.value as? TripDetailUiState.Success ?: return
        if (current.descriptionState is DescriptionState.Loading) return
        if (!_isAiAvailable.value) return
        val trip = lastTrip ?: return
        val destinations = lastDestinations
        _uiState.value = current.copy(descriptionState = DescriptionState.Loading)
        generateDescription(trip, destinations)
    }

    /**
     * Clears the current AI description and removes it from the database.
     * Reverts to the previous state if the DB update fails.
     */
    fun deleteDescription() {
        val current = _uiState.value as? TripDetailUiState.Success ?: return
        val trip = lastTrip ?: return
        val previousDescriptionState = current.descriptionState
        // When AI is not available, there is nothing to generate after deletion, so use
        // Unavailable as the optimistic state to avoid a transient "Generate" button flash.
        val optimisticState = if (_isAiAvailable.value) DescriptionState.None else DescriptionState.Unavailable
        _uiState.value = current.copy(descriptionState = optimisticState)
        viewModelScope.launch {
            try {
                saveTripDescriptionUseCase(trip, null)
            } catch (e: Exception) {
                Log.e(TAG, "Failed to delete trip description", e)
                val latest = _uiState.value
                if (latest !is TripDetailUiState.Success) return@launch
                if (latest.descriptionState != optimisticState) return@launch
                _uiState.value = latest.copy(descriptionState = previousDescriptionState)
            }
        }
    }

    /**
     * Removes the source document link from the AI description while keeping the text.
     * No-op if the description does not have a source document link.
     */
    fun onClearDescriptionSource() {
        val current = _uiState.value as? TripDetailUiState.Success ?: return
        val descState = current.descriptionState as? DescriptionState.Available ?: return
        if (descState.sourceDocumentId == null) return
        val trip = lastTrip ?: return
        _uiState.value = current.copy(
            descriptionState = descState.copy(sourceDocumentId = null, sourceDocumentName = null),
        )
        viewModelScope.launch {
            try {
                saveTripDescriptionUseCase(trip, descState.text, sourceDocumentId = null)
            } catch (e: Exception) {
                Log.e(TAG, "Failed to clear description source document", e)
                val latest = _uiState.value as? TripDetailUiState.Success ?: return@launch
                // Skip rollback if the description is no longer Available (e.g. it was deleted
                // concurrently), or if something else has already set a new source document link.
                val latestDesc = latest.descriptionState as? DescriptionState.Available
                    ?: return@launch
                if (latestDesc.sourceDocumentId != null) return@launch
                _uiState.value = latest.copy(descriptionState = descState)
            }
        }
    }

    /**
     * Re-triggers "what's next" generation with the current date and time.
     *
     * No-op if generation is already in progress.
     */
    fun refreshWhatsNext() {
        val current = _uiState.value as? TripDetailUiState.Success ?: return
        if (current.whatsNextState is WhatsNextState.Loading) return
        if (!_isAiAvailable.value) return
        val trip = lastTrip ?: return
        val destinations = lastDestinations
        val activities = lastActivities
        _uiState.value = current.copy(whatsNextState = WhatsNextState.Loading)
        generateWhatsNext(trip, destinations, activities)
    }

    fun onEditClick() {
        val trip = lastTrip ?: return
        _dialogState.update { it.copy(editForm = TripEditForm(trip)) }
    }

    fun onEditFormChange(form: TripEditForm) {
        _dialogState.update { it.copy(editForm = form) }
    }

    fun onDismissEditDialog() {
        _dialogState.update { it.copy(editForm = null) }
    }

    fun onSaveEdit() {
        val form = _dialogState.value.editForm?.takeIf { it.isValid } ?: return
        onDismissEditDialog()
        viewModelScope.launch {
            editTrip(form.tripId, form.title, form.imageUri, form.timezone)
        }
    }

    fun onToggleFavorite() {
        viewModelScope.launch { toggleFavorite(tripId) }
    }

    /** Archives the trip, or unarchives it if it is already archived. */
    fun onToggleArchived() {
        val trip = lastTrip ?: return
        viewModelScope.launch {
            val change = ArchiveChange(tripId, isArchived = !trip.isArchived)
            setArchived(change.isArchived)
            _events.send(TripDetailEvent.ArchiveChanged(change))
        }
    }

    fun onUndoArchiveChange(change: ArchiveChange) {
        viewModelScope.launch { setArchived(!change.isArchived) }
    }

    private suspend fun setArchived(isArchived: Boolean) {
        if (isArchived) archiveTrip(tripId) else unarchiveTrip(tripId)
    }

    fun onDeleteClick() {
        _dialogState.update { it.copy(showDeleteDialog = true) }
    }

    fun onDismissDeleteDialog() {
        _dialogState.update { it.copy(showDeleteDialog = false) }
    }

    fun onConfirmDelete() {
        onDismissDeleteDialog()
        val trip = lastTrip ?: return
        if (isDeleting) return
        isDeleting = true
        viewModelScope.launch {
            try {
                deleteTrip(trip)
                _events.send(TripDetailEvent.Deleted)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                isDeleting = false
                Log.e(TAG, "Failed to delete trip", e)
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        _events.close()
    }

    private fun generateDescription(trip: Trip, destinations: List<Destination>) {
        viewModelScope.launch {
            val text = try {
                generateTripDescriptionUseCase(trip, destinations)
            } catch (e: Exception) {
                Log.e(TAG, "Failed to generate trip description", e)
                val current = _uiState.value
                if (current is TripDetailUiState.Success) {
                    _uiState.value = current.copy(descriptionState = DescriptionState.Error)
                }
                return@launch
            }

            if (text == null) {
                val current = _uiState.value
                if (current is TripDetailUiState.Success) {
                    _uiState.value = current.copy(descriptionState = DescriptionState.Unavailable)
                }
                return@launch
            }

            // Show the generated text in the UI immediately, even if the DB save fails.
            val current = _uiState.value
            if (current is TripDetailUiState.Success) {
                _uiState.value = current.copy(descriptionState = DescriptionState.Available(text))
            }

            try {
                // Use the latest trip: it may have been edited, favorited or archived meanwhile.
                saveTripDescriptionUseCase(lastTrip ?: trip, text)
            } catch (e: Exception) {
                Log.e(TAG, "Generated description displayed but not saved to database", e)
            }
        }
    }

    private fun generateWhatsNext(trip: Trip, destinations: List<Destination>, activities: List<Activity>) {
        val current = _uiState.value as? TripDetailUiState.Success ?: return
        // Record the itinerary key (excluding nextStep/nextStepDeadline) before launching so the
        // stale-check is correct even if the coroutine is cancelled.
        whatsNextGeneratedForInputs = Triple(trip.itineraryKey(), destinations, activities)
        _uiState.value = current.copy(whatsNextState = WhatsNextState.Loading)
        viewModelScope.launch {
            val text = try {
                generateWhatsNextUseCase(trip, destinations, activities)
            } catch (e: Exception) {
                Log.e(TAG, "Failed to generate what's next notice", e)
                val latest = _uiState.value
                if (latest is TripDetailUiState.Success) {
                    _uiState.value = latest.copy(whatsNextState = WhatsNextState.Error)
                }
                return@launch
            }

            if (text == null) {
                val latest = _uiState.value
                if (latest is TripDetailUiState.Success) {
                    _uiState.value = latest.copy(whatsNextState = WhatsNextState.Unavailable)
                }
                return@launch
            }

            // Show the generated text in the UI immediately, even if the DB save fails.
            val latest = _uiState.value
            if (latest is TripDetailUiState.Success) {
                _uiState.value = latest.copy(whatsNextState = WhatsNextState.Available(text))
            }

            // Persist the notice along with the deadline so it survives app restarts and
            // auto-expires when the next upcoming itinerary event passes.
            // Pass tripId (not the captured trip object) so this partial update cannot overwrite
            // concurrent user edits that occurred during generation.
            val deadline = computeNextStepDeadline(
                destinations = destinations,
                activities = activities,
                now = ZonedDateTime.now(),
            )
            try {
                saveTripWhatsNextUseCase(trip.id, text, deadline)
            } catch (e: Exception) {
                Log.e(TAG, "Generated what's next displayed but not saved to database", e)
            }
        }
    }

    /**
     * Returns the next [MAX_UPCOMING_EVENTS] itinerary events (arrivals and departures) that
     * occur after [now], sorted chronologically.
     */
    private fun computeUpcomingEvents(destinations: List<Destination>, now: ZonedDateTime): List<UpcomingEvent> {
        return destinations
            .flatMap { dest ->
                buildList {
                    dest.arrivalDateTime?.let { dt ->
                        if (dt.isAfter(now)) add(
                            UpcomingEvent(dt, dest.name, dest.id, UpcomingEvent.EventType.ARRIVAL),
                        )
                    }
                    dest.departureDateTime?.let { dt ->
                        if (dt.isAfter(now)) add(
                            UpcomingEvent(dt, dest.name, dest.id, UpcomingEvent.EventType.DEPARTURE),
                        )
                    }
                }
            }
            .sortedBy { it.dateTime }
            .take(MAX_UPCOMING_EVENTS)
    }

    companion object {
        private const val TAG = "TripDetailViewModel"
        private const val MAX_UPCOMING_EVENTS = 3
    }
}

/**
 * Returns a copy of this trip without the fields that have no bearing on the itinerary, used as
 * a stable key for detecting itinerary changes. Saving a "what's next" notice, favoriting,
 * archiving or changing the cover therefore doesn't trigger a new generation.
 */
private fun Trip.itineraryKey() = copy(
    nextStep = null,
    nextStepDeadline = null,
    isFavorite = false,
    isArchived = false,
    imageUri = null,
)

private data class WhatsNextInputs(
    val trip: Trip?,
    val destinations: List<Destination>,
    val activities: List<Activity>,
    val aiAvailable: Boolean,
)
