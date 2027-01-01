package cat.company.wandervault

import cat.company.wandervault.domain.model.Activity
import cat.company.wandervault.domain.model.Destination
import cat.company.wandervault.domain.model.Hotel
import cat.company.wandervault.domain.model.Trip
import cat.company.wandervault.domain.repository.ActivityRepository
import cat.company.wandervault.domain.repository.HotelRepository
import cat.company.wandervault.domain.repository.TranslationRepository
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
import cat.company.wandervault.ui.screens.LocationDetailUiState
import cat.company.wandervault.ui.screens.LocationDetailViewModel
import cat.company.wandervault.ui.screens.NotesTranslationState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class LocationDetailViewModelTest {

    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    private val itinerary = InMemoryItinerary(
        Destination(1, 1, "Madrid", 0),
        Destination(2, 1, "Rome", 1, notes = "Bonjour tout le monde"),
        Destination(3, 1, "Madrid", 2),
    )
    private val hotel = MutableStateFlow<Hotel?>(null)
    private val hotels = object : HotelRepository by unused() {
        override fun getHotelForDestination(destinationId: Int): Flow<Hotel?> = hotel
        override suspend fun saveHotel(hotel: Hotel) {
            this@LocationDetailViewModelTest.hotel.value = hotel.copy(id = 7)
        }
        override suspend fun deleteHotel(hotel: Hotel) {
            this@LocationDetailViewModelTest.hotel.value = null
        }
    }
    private val activities = MutableStateFlow(emptyList<Activity>())
    private val activityRepository = object : ActivityRepository by unused() {
        override fun getActivitiesForDestination(destinationId: Int): Flow<List<Activity>> = activities
        override suspend fun saveActivity(activity: Activity) =
            activities.update { list -> list.filter { it.id != activity.id } + activity.copy(id = 4) }
        override suspend fun deleteActivity(activity: Activity) = activities.update { it - activity }
    }
    private val translation = object : TranslationRepository {
        override suspend fun detectLanguage(text: String): String? = if (text.startsWith("Bonjour")) "fr" else "en"
        override fun isTranslationSupported(languageTag: String): Boolean = true
        override suspend fun translate(text: String, sourceLanguage: String, targetLanguage: String): String? =
            "Hello everyone"
    }

    private fun viewModel(destinationId: Int = 2) = LocationDetailViewModel(
        getDestinationById = GetDestinationByIdUseCase(itinerary),
        getArrivalTransport = GetArrivalTransportForDestinationUseCase(itinerary),
        getDestinationsForTrip = GetDestinationsForTripUseCase(itinerary),
        getHotelForDestination = GetHotelForDestinationUseCase(hotels),
        saveHotel = SaveHotelUseCase(hotels),
        deleteHotel = DeleteHotelUseCase(hotels),
        updateDestination = UpdateDestinationUseCase(itinerary),
        getDocumentById = GetDocumentByIdUseCase(InMemoryDocumentRepository()),
        getActivitiesForDestination = GetActivitiesForDestinationUseCase(activityRepository),
        saveActivity = SaveActivityUseCase(activityRepository),
        deleteActivity = DeleteActivityUseCase(activityRepository),
        detectLanguage = DetectLanguageUseCase(translation),
        translateText = TranslateTextUseCase(translation),
        getTranslationTargetLanguage = GetTranslationTargetLanguageUseCase(FakeAppPreferences(aiLanguage = "en")),
        scanTravelDocument = ScanTravelDocumentUseCase(unused()),
        getDefaultZoneId = GetDefaultZoneIdUseCase(InMemoryTripRepository(Trip(1, "Trip")), FakeAppPreferences()),
    ).apply { loadDestination(destinationId) }

    private val LocationDetailViewModel.state get() = uiState.value as LocationDetailUiState.Success

    @Test
    fun `the hotel is saved after a pause, and deleted once its fields are empty`() = runTest {
        val viewModel = viewModel()

        viewModel.onHotelNameChange(" Hotel Roma ")
        assertNull(hotel.value)
        advanceUntilIdle()
        assertEquals(Hotel(7, 2, "Hotel Roma"), hotel.value)

        viewModel.onHotelNameChange("")
        advanceUntilIdle()
        assertNull(hotel.value)
    }

    @Test
    fun `the first and last stop can't have a hotel`() = runTest {
        for (id in listOf(1, 3)) {
            viewModel(destinationId = id).onHotelNameChange("Hotel")
            advanceUntilIdle()
            assertNull(hotel.value)
        }
    }

    @Test
    fun `typing isn't lost when something else changes`() = runTest {
        val viewModel = viewModel()

        viewModel.onNotesChange("Half a sen")
        viewModel.onHotelNameChange("Hot")
        activities.value = listOf(Activity(1, 2, "Colosseum"))

        assertEquals("Half a sen", viewModel.state.notes)
        assertEquals("Hot", viewModel.state.hotelEditState.name)
        advanceUntilIdle()
        assertEquals("Half a sen", itinerary.destination(2).notes)
    }

    @Test
    fun `leaving the screen saves at once`() = runTest {
        val viewModel = viewModel()

        viewModel.onNotesChange("  ")
        viewModel.onSave()

        assertNull(itinerary.destination(2).notes)
    }

    @Test
    fun `an activity needs a title`() = runTest {
        val viewModel = viewModel()

        viewModel.onOpenNewActivityDraft()
        viewModel.onSaveActivityDraft()
        assertTrue(activities.value.isEmpty())

        viewModel.onActivityDraftTitleChange(" Colosseum ")
        viewModel.onSaveActivityDraft()
        assertEquals(listOf(Activity(4, 2, "Colosseum")), activities.value)
        assertNull(viewModel.state.activityDraft)

        viewModel.onDeleteActivity(activities.value.single())
        assertTrue(viewModel.state.activities.isEmpty())
    }

    @Test
    fun `editing an activity keeps its link to a document`() = runTest {
        val viewModel = viewModel()
        val booked = Activity(4, 2, "Museum", confirmationNumber = "X1", sourceDocumentId = 9)
        activities.value = listOf(booked)

        viewModel.onEditActivity(booked)
        viewModel.onActivityDraftTitleChange("Vatican Museums")
        viewModel.onSaveActivityDraft()

        assertEquals(listOf(booked.copy(title = "Vatican Museums")), activities.value)
    }

    @Test
    fun `notes are only replaced by their translation when asked`() = runTest {
        val viewModel = viewModel()
        advanceUntilIdle()
        assertEquals("fr", viewModel.state.notesLanguage.detectedLanguage)
        assertTrue(viewModel.state.notesLanguage.canTranslate)

        viewModel.onTranslateNotes()
        assertEquals(
            NotesTranslationState.Translated("Hello everyone", "fr", "en"),
            viewModel.state.notesLanguage.translation,
        )
        assertEquals("Bonjour tout le monde", viewModel.state.notes)

        viewModel.onReplaceNotesWithTranslation()
        advanceUntilIdle()
        assertEquals("Hello everyone", itinerary.destination(2).notes)
        assertEquals(NotesTranslationState.Idle, viewModel.state.notesLanguage.translation)
    }
}
