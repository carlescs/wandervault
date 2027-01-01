package cat.company.wandervault.ui.screens

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import cat.company.wandervault.domain.model.Activity
import cat.company.wandervault.domain.model.Hotel
import cat.company.wandervault.domain.usecase.DeleteActivityUseCase
import cat.company.wandervault.domain.usecase.DeleteHotelUseCase
import cat.company.wandervault.domain.usecase.DetectLanguageUseCase
import cat.company.wandervault.domain.usecase.GetActivitiesForDestinationUseCase
import cat.company.wandervault.domain.usecase.GetArrivalTransportForDestinationUseCase
import cat.company.wandervault.domain.usecase.GetDefaultZoneIdUseCase
import cat.company.wandervault.domain.usecase.GetDestinationByIdUseCase
import cat.company.wandervault.domain.usecase.GetDestinationsForTripUseCase
import cat.company.wandervault.domain.usecase.GetDocumentByIdUseCase
import cat.company.wandervault.domain.usecase.GetHotelForDestinationUseCase
import cat.company.wandervault.domain.usecase.GetTranslationTargetLanguageUseCase
import cat.company.wandervault.domain.usecase.SaveActivityUseCase
import cat.company.wandervault.domain.usecase.SaveHotelUseCase
import cat.company.wandervault.domain.usecase.ScanTravelDocumentUseCase
import cat.company.wandervault.domain.usecase.TranslateTextUseCase
import cat.company.wandervault.domain.usecase.UpdateDestinationUseCase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.ZonedDateTime

/**
 * ViewModel for the Location Detail screen.
 *
 * Each instance is scoped to a single destination ID via a Koin key. Hotel edits are tracked
 * in memory and auto-saved to the database after a short debounce; [onSave] can also be called
 * explicitly (e.g. on navigate-away) to flush any pending edits immediately.
 *
 * @param getDestinationById Use-case that fetches a single destination by ID.
 * @param getArrivalTransport Use-case that fetches the transport used to arrive at a destination.
 * @param getDestinationsForTrip Use-case that fetches all destinations for a trip, used to
 *   determine whether the destination is the first or last stop.
 * @param getHotelForDestination Use-case that fetches the hotel for a destination.
 * @param saveHotel Use-case that persists a hotel record.
 * @param deleteHotel Use-case that removes a hotel record.
 * @param updateDestination Use-case that persists changes to a destination (e.g. notes).
 * @param getDocumentById Use-case that resolves a [cat.company.wandervault.domain.model.TripDocument]
 *   by its ID; used to look up the name of the source document linked to a hotel record.
 * @param getActivitiesForDestination Use-case that fetches activities for a destination.
 * @param saveActivity Use-case that persists an activity record.
 * @param deleteActivity Use-case that removes an activity record.
 * @param detectLanguage Use-case that detects the language the notes are written in.
 * @param translateText Use-case that translates the notes on-device.
 * @param getTranslationTargetLanguage Use-case that resolves the language notes are translated into.
 * @param scanTravelDocument Use-case that extracts hotel details from a photo of a reservation
 *   using on-device ML Kit Text Recognition.
 * @param getDefaultZoneId Use-case that resolves the timezone for newly picked date-times.
 */
class LocationDetailViewModel(
    private val getDestinationById: GetDestinationByIdUseCase,
    private val getArrivalTransport: GetArrivalTransportForDestinationUseCase,
    private val getDestinationsForTrip: GetDestinationsForTripUseCase,
    private val getHotelForDestination: GetHotelForDestinationUseCase,
    private val saveHotel: SaveHotelUseCase,
    private val deleteHotel: DeleteHotelUseCase,
    private val updateDestination: UpdateDestinationUseCase,
    private val getDocumentById: GetDocumentByIdUseCase,
    private val getActivitiesForDestination: GetActivitiesForDestinationUseCase,
    private val saveActivity: SaveActivityUseCase,
    private val deleteActivity: DeleteActivityUseCase,
    private val detectLanguage: DetectLanguageUseCase,
    private val translateText: TranslateTextUseCase,
    private val getTranslationTargetLanguage: GetTranslationTargetLanguageUseCase,
    private val scanTravelDocument: ScanTravelDocumentUseCase,
    private val getDefaultZoneId: GetDefaultZoneIdUseCase,
) : ViewModel() {

    private val _destinationId = MutableStateFlow<Int?>(null)

    /**
     * True when the user has made unsaved hotel edits. While true, incoming DB emissions do not
     * overwrite the hotel edit state. Reset to false after a save so the next emission refreshes
     * from the persisted record (picking up the real DB-assigned ID on first insert).
     */
    private var _hasUnsavedHotelEdits = false

    /**
     * True when the user has made unsaved notes edits. While true, incoming DB emissions do not
     * overwrite the notes edit state. Reset to false after a save.
     */
    private var _hasUnsavedNotesEdits = false

    /** The activity currently being created or edited. `null` means the form is closed. */
    private val _activityDraft = MutableStateFlow<ActivityEditState?>(null)

    /** Language detection and translation state for the notes. */
    private val _notesLanguage = MutableStateFlow(NotesLanguageState())

    /** The in-flight notes translation, if any. */
    private var translationJob: Job? = null

    private val _uiState = MutableStateFlow<LocationDetailUiState>(LocationDetailUiState.Loading)
    val uiState: StateFlow<LocationDetailUiState> = _uiState.asStateFlow()

    private val _scanState = MutableStateFlow<DocumentScanUiState>(DocumentScanUiState.Idle)

    /** State of the current hotel-reservation scan, if any. */
    val scanState: StateFlow<DocumentScanUiState> = _scanState.asStateFlow()

    private var scanJob: Job? = null

    init {
        viewModelScope.launch {
            _destinationId
                .filterNotNull()
                .flatMapLatest { id ->
                    combine(
                        getDestinationById(id),
                        getArrivalTransport(id),
                        getHotelForDestination(id),
                        getActivitiesForDestination(id),
                    ) { destination, arrivalTransport, hotel, activities ->
                        Pair(Triple(destination, arrivalTransport, hotel), activities)
                    }.flatMapLatest { (triple, activities) ->
                        val (destination, arrivalTransport, hotel) = triple
                        if (destination == null) {
                            flowOf(LocationDetailUiState.Error)
                        } else {
                            combine(
                                getDestinationsForTrip(destination.tripId),
                                _activityDraft,
                                _notesLanguage,
                                getDefaultZoneId(destination.tripId),
                            ) { tripDestinations, activityDraft, notesLanguage, defaultZoneId ->
                                val firstPosition = tripDestinations.firstOrNull()?.position
                                val lastPosition = tripDestinations.lastOrNull()?.position
                                val isFirst = destination.position == firstPosition
                                val isLast = destination.position == lastPosition
                                val hotelEditState = if (_hasUnsavedHotelEdits &&
                                    _uiState.value is LocationDetailUiState.Success
                                ) {
                                    (_uiState.value as LocationDetailUiState.Success).hotelEditState
                                } else {
                                    val sourceDocName = hotel?.sourceDocumentId?.let { docId ->
                                        getDocumentById(docId).first()?.name
                                    }
                                    hotel?.toEditState(sourceDocName) ?: HotelEditState()
                                }
                                val notes = if (_hasUnsavedNotesEdits &&
                                    _uiState.value is LocationDetailUiState.Success
                                ) {
                                    (_uiState.value as LocationDetailUiState.Success).notes
                                } else {
                                    destination.notes ?: ""
                                }
                                LocationDetailUiState.Success(
                                    destination = destination,
                                    arrivalTransport = arrivalTransport,
                                    isFirst = isFirst,
                                    isLast = isLast,
                                    hotelEditState = hotelEditState,
                                    notes = notes,
                                    notesLanguage = notesLanguage,
                                    activities = activities,
                                    activityDraft = activityDraft,
                                    defaultZoneId = defaultZoneId,
                                )
                            }
                        }
                    }
                }
                .collect { state -> _uiState.value = state }
        }

        // Auto-save: persist hotel and notes changes after a short debounce once editing stops.
        // Uses collect (not collectLatest) so that a DB-triggered _uiState emission cannot cancel
        // an in-flight persistHotel() or persistNotes() call after the unsaved-edits flag is
        // already cleared.
        viewModelScope.launch {
            _uiState
                .debounce(AUTO_SAVE_DEBOUNCE_MS)
                .collect {
                    persistHotel()
                    persistNotes()
                }
        }

        // Detect the notes language once the user stops typing (and whenever notes are loaded).
        viewModelScope.launch {
            _uiState
                .map { (it as? LocationDetailUiState.Success)?.notes }
                .filterNotNull()
                .distinctUntilChanged()
                .debounce(LANGUAGE_DETECTION_DEBOUNCE_MS)
                .collectLatest { notes -> detectNotesLanguage(notes) }
        }
    }

    /** Switch the screen to display the destination with the given [id]. */
    fun loadDestination(id: Int) {
        if (_destinationId.value != id) {
            _uiState.value = LocationDetailUiState.Loading
            _hasUnsavedHotelEdits = false
            _hasUnsavedNotesEdits = false
            _activityDraft.value = null
            scanJob?.cancel()
            _scanState.value = DocumentScanUiState.Idle
            translationJob?.cancel()
            _notesLanguage.value = NotesLanguageState()
            _destinationId.value = id
        }
    }

    /** Updates the hotel name field. */
    fun onHotelNameChange(value: String) {
        _hasUnsavedHotelEdits = true
        updateHotelEditState { copy(name = value) }
    }

    /** Updates the hotel address field. */
    fun onHotelAddressChange(value: String) {
        _hasUnsavedHotelEdits = true
        updateHotelEditState { copy(address = value) }
    }

    /** Updates the hotel reservation number field. */
    fun onHotelReservationNumberChange(value: String) {
        _hasUnsavedHotelEdits = true
        updateHotelEditState { copy(reservationNumber = value) }
    }

    /** Updates the notes field. */
    fun onNotesChange(value: String) {
        _hasUnsavedNotesEdits = true
        val current = _uiState.value as? LocationDetailUiState.Success ?: return
        _uiState.value = current.copy(notes = value)
        // Any existing translation no longer matches the edited notes.
        if (_notesLanguage.value.translation != NotesTranslationState.Idle) {
            translationJob?.cancel()
            _notesLanguage.update { it.copy(translation = NotesTranslationState.Idle) }
        }
    }

    // ── Hotel reservation scanning ────────────────────────────────────────────

    /**
     * Scans the image at [imageUri] (hotel reservation, booking confirmation, …) on-device and,
     * when hotel details are found, moves to [DocumentScanUiState.Review] so the user can
     * confirm them. Nothing is saved until [onApplyScannedHotel] is called.
     */
    fun onScanDocument(imageUri: String) {
        scanJob?.cancel()
        _scanState.value = DocumentScanUiState.Scanning
        scanJob = viewModelScope.launch {
            _scanState.value = try {
                val info = scanTravelDocument(imageUri)
                if (info == null || !info.hasHotelFields) {
                    DocumentScanUiState.NothingFound
                } else {
                    DocumentScanUiState.Review(info)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                DocumentScanUiState.Error
            }
        }
    }

    /** Cancels or closes the current scan without saving anything. */
    fun onDismissScan() {
        scanJob?.cancel()
        _scanState.value = DocumentScanUiState.Idle
    }

    /**
     * Applies user-confirmed scanned hotel values. Blank values leave the existing fields
     * unchanged. The change is persisted by the auto-save debounce.
     */
    fun onApplyScannedHotel(name: String, address: String, reservationNumber: String) {
        _scanState.value = DocumentScanUiState.Idle
        val current = _uiState.value as? LocationDetailUiState.Success ?: return
        if (current.isFirst || current.isLast) return
        _hasUnsavedHotelEdits = true
        updateHotelEditState {
            copy(
                name = name.ifBlank { this.name },
                address = address.ifBlank { this.address },
                reservationNumber = reservationNumber.ifBlank { this.reservationNumber },
            )
        }
    }

    // ── Notes language detection & translation ────────────────────────────────

    /**
     * Translates the current notes from the detected language into the target language using
     * on-device ML Kit Translation. The result is shown alongside the notes and is only written
     * back to the notes when the user calls [onReplaceNotesWithTranslation].
     */
    fun onTranslateNotes() {
        val state = _uiState.value as? LocationDetailUiState.Success ?: return
        val language = _notesLanguage.value
        val source = language.detectedLanguage ?: return
        val target = language.targetLanguage ?: return
        if (!language.canTranslate || language.translation == NotesTranslationState.Translating) return
        val notes = state.notes
        _notesLanguage.update { it.copy(translation = NotesTranslationState.Translating) }
        translationJob = viewModelScope.launch {
            val result = try {
                translateText(notes, source, target)?.let { translated ->
                    NotesTranslationState.Translated(
                        text = translated.text,
                        sourceLanguage = translated.sourceLanguage,
                        targetLanguage = translated.targetLanguage,
                    )
                } ?: NotesTranslationState.Unsupported
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                NotesTranslationState.Error
            }
            _notesLanguage.update { it.copy(translation = result) }
        }
    }

    /** Hides the translation (cancelling it if still in progress). */
    fun onDismissNotesTranslation() {
        translationJob?.cancel()
        _notesLanguage.update { it.copy(translation = NotesTranslationState.Idle) }
    }

    /** Replaces the notes with the current translation; persisted via auto-save. */
    fun onReplaceNotesWithTranslation() {
        val translated = _notesLanguage.value.translation as? NotesTranslationState.Translated ?: return
        onNotesChange(translated.text)
    }

    /** Flushes any pending hotel edits immediately (e.g. on navigate-away). */
    fun onSave() {
        viewModelScope.launch {
            persistHotel()
            persistNotes()
        }
    }

    /**
     * Removes the source document link from the hotel record.
     * The change will be persisted via the auto-save debounce.
     */
    fun onClearHotelSourceDocument() {
        val current = _uiState.value as? LocationDetailUiState.Success ?: return
        if (current.hotelEditState.sourceDocumentId == null) return
        _hasUnsavedHotelEdits = true
        updateHotelEditState { copy(sourceDocumentId = null, sourceDocumentName = null) }
    }

    // ── Activity draft management ─────────────────────────────────────────────

    /** Opens a blank activity draft form for creating a new activity. */
    fun onOpenNewActivityDraft() {
        _activityDraft.value = ActivityEditState()
    }

    /**
     * Opens the activity draft form pre-populated with an existing [activity] for editing.
     */
    fun onEditActivity(activity: Activity) {
        _activityDraft.value = ActivityEditState(
            id = activity.id,
            title = activity.title,
            description = activity.description,
            dateTime = activity.dateTime,
            confirmationNumber = activity.confirmationNumber,
            sourceDocumentId = activity.sourceDocumentId,
        )
    }

    /** Closes the activity draft form without saving. */
    fun onCloseActivityDraft() {
        _activityDraft.value = null
    }

    /** Updates the title field of the activity draft. */
    fun onActivityDraftTitleChange(value: String) {
        _activityDraft.value = _activityDraft.value?.copy(title = value)
    }

    /** Updates the description field of the activity draft. */
    fun onActivityDraftDescriptionChange(value: String) {
        _activityDraft.value = _activityDraft.value?.copy(description = value)
    }

    /** Updates the date/time field of the activity draft. */
    fun onActivityDraftDateTimeChange(value: ZonedDateTime?) {
        _activityDraft.value = _activityDraft.value?.copy(dateTime = value)
    }

    /** Updates the confirmation number field of the activity draft. */
    fun onActivityDraftConfirmationNumberChange(value: String) {
        _activityDraft.value = _activityDraft.value?.copy(confirmationNumber = value)
    }

    /** Saves the current activity draft to the database and closes the form. */
    fun onSaveActivityDraft() {
        val draft = _activityDraft.value ?: return
        if (draft.title.isBlank()) return
        val destinationId = (_uiState.value as? LocationDetailUiState.Success)?.destination?.id ?: return
        viewModelScope.launch {
            saveActivity(
                Activity(
                    id = draft.id,
                    destinationId = destinationId,
                    title = draft.title.trim(),
                    description = draft.description.trim(),
                    dateTime = draft.dateTime,
                    confirmationNumber = draft.confirmationNumber.trim(),
                    sourceDocumentId = draft.sourceDocumentId,
                ),
            )
            _activityDraft.value = null
        }
    }

    /** Deletes the given [activity] from the database. */
    fun onDeleteActivity(activity: Activity) {
        viewModelScope.launch {
            deleteActivity(activity)
        }
    }

    // ── Internal helpers ──────────────────────────────────────────────────────

    private suspend fun persistHotel() {
        if (!_hasUnsavedHotelEdits) return
        val state = _uiState.value as? LocationDetailUiState.Success ?: return
        if (state.isFirst || state.isLast) {
            _hasUnsavedHotelEdits = false
            return
        }
        val destinationId = state.destination.id
        val edit = state.hotelEditState
        _hasUnsavedHotelEdits = false

        val hasContent = edit.name.isNotBlank() || edit.address.isNotBlank() || edit.reservationNumber.isNotBlank()
        if (hasContent) {
            saveHotel(
                Hotel(
                    id = edit.id,
                    destinationId = destinationId,
                    name = edit.name.trim(),
                    address = edit.address.trim(),
                    reservationNumber = edit.reservationNumber.trim(),
                    sourceDocumentId = edit.sourceDocumentId,
                ),
            )
        } else if (edit.id > 0) {
            // All fields cleared – delete the persisted hotel row so clearing is reflected in DB.
            deleteHotel(Hotel(id = edit.id, destinationId = destinationId))
        }
    }

    private inline fun updateHotelEditState(update: HotelEditState.() -> HotelEditState) {
        val current = _uiState.value as? LocationDetailUiState.Success ?: return
        _uiState.value = current.copy(hotelEditState = current.hotelEditState.update())
    }

    private suspend fun persistNotes() {
        if (!_hasUnsavedNotesEdits) return
        val state = _uiState.value as? LocationDetailUiState.Success ?: return
        _hasUnsavedNotesEdits = false
        val updatedNotes = state.notes.trim().takeIf { it.isNotEmpty() }
        updateDestination(state.destination.copy(notes = updatedNotes))
    }

    private suspend fun detectNotesLanguage(notes: String) {
        val target = getTranslationTargetLanguage()
        val (detected, failed) = try {
            detectLanguage(notes) to false
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null to true
        }
        _notesLanguage.update { current ->
            current.copy(
                detectedLanguage = detected,
                targetLanguage = target,
                canTranslate = detected != null && translateText.canTranslate(detected, target),
                detectionFailed = failed,
            )
        }
    }

    companion object {
        private const val AUTO_SAVE_DEBOUNCE_MS = 300L
        private const val LANGUAGE_DETECTION_DEBOUNCE_MS = 600L
    }
}

private fun Hotel.toEditState(sourceDocumentName: String? = null) = HotelEditState(
    id = id,
    name = name,
    address = address,
    reservationNumber = reservationNumber,
    sourceDocumentId = sourceDocumentId,
    sourceDocumentName = sourceDocumentName,
)

