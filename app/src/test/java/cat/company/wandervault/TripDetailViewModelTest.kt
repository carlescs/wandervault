package cat.company.wandervault

import cat.company.wandervault.domain.model.Activity
import cat.company.wandervault.domain.model.Destination
import cat.company.wandervault.domain.model.Trip
import cat.company.wandervault.domain.repository.ActivityRepository
import cat.company.wandervault.domain.repository.DestinationRepository
import cat.company.wandervault.domain.repository.TripDescriptionRepository
import cat.company.wandervault.domain.repository.TripDocumentRepository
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
import cat.company.wandervault.ui.screens.ArchiveChange
import cat.company.wandervault.ui.screens.TripDetailEvent
import cat.company.wandervault.ui.screens.TripDetailUiState
import cat.company.wandervault.ui.screens.TripDetailViewModel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.ZonedDateTime

@OptIn(ExperimentalCoroutinesApi::class)
class TripDetailViewModelTest {

    private val trips = InMemoryTripRepository(Trip(1, "Paris"))
    private val ai = FakeAi()

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun viewModel(): TripDetailViewModel {
        val destinations = object : DestinationRepository by unused() {
            override fun getDestinationsForTrip(tripId: Int): Flow<List<Destination>> = flowOf(emptyList())
        }
        val activities = object : ActivityRepository by unused() {
            override fun getActivitiesForTrip(tripId: Int): Flow<List<Activity>> = flowOf(emptyList())
        }
        val documents = object : TripDocumentRepository by unused() {
            override suspend fun getAllDocumentUrisForTrip(tripId: Int): List<String> = emptyList()
        }
        val images = FakeImageRepository()
        return TripDetailViewModel(
            tripId = 1,
            getTripUseCase = GetTripUseCase(trips),
            getDestinationsForTripUseCase = GetDestinationsForTripUseCase(destinations),
            generateTripDescriptionUseCase = GenerateTripDescriptionUseCase(ai),
            saveTripDescriptionUseCase = SaveTripDescriptionUseCase(trips),
            generateWhatsNextUseCase = GenerateWhatsNextUseCase(ai),
            saveTripWhatsNextUseCase = SaveTripWhatsNextUseCase(trips),
            getActivitiesForTripUseCase = GetActivitiesForTripUseCase(activities),
            getDocumentById = GetDocumentByIdUseCase(documents),
            editTrip = EditTripUseCase(trips, images),
            toggleFavorite = ToggleFavoriteTripUseCase(trips),
            archiveTrip = ArchiveTripUseCase(trips),
            unarchiveTrip = UnarchiveTripUseCase(trips),
            deleteTrip = DeleteTripUseCase(trips, documents, images),
        )
    }

    @Test
    fun `deleting closes the screen without showing an error`() = runTest {
        val viewModel = viewModel()

        viewModel.onDeleteClick()
        assertTrue(viewModel.dialogState.value.showDeleteDialog)
        viewModel.onConfirmDelete()

        assertNull(trips.trip(1))
        assertEquals(TripDetailEvent.Deleted, viewModel.events.first())
        assertTrue(viewModel.uiState.value is TripDetailUiState.Success)
    }

    @Test
    fun `favoriting and archiving don't regenerate what's next but renaming does`() {
        val viewModel = viewModel()
        assertEquals(1, ai.whatsNextCalls)

        viewModel.onToggleFavorite()
        viewModel.onToggleArchived()
        assertEquals(1, ai.whatsNextCalls)

        viewModel.onEditClick()
        viewModel.onEditFormChange(viewModel.dialogState.value.editForm!!.copy(title = "Rome"))
        viewModel.onSaveEdit()
        assertEquals("Rome", trips.trip(1)?.title)
        assertEquals(2, ai.whatsNextCalls)
    }

    @Test
    fun `archiving can be undone`() = runTest {
        val viewModel = viewModel()

        viewModel.onToggleArchived()
        assertEquals(true, trips.trip(1)?.isArchived)
        val event = viewModel.events.first() as TripDetailEvent.ArchiveChanged
        assertEquals(ArchiveChange(1, isArchived = true), event.change)
        viewModel.onUndoArchiveChange(event.change)

        assertEquals(false, trips.trip(1)?.isArchived)
    }

    @Test
    fun `changes made while a summary is generated are kept`() {
        val viewModel = viewModel()

        viewModel.regenerateDescription()
        viewModel.onToggleFavorite()
        ai.description.complete("Lovely trip")

        assertEquals("Lovely trip", trips.trip(1)?.aiDescription)
        assertEquals(true, trips.trip(1)?.isFavorite)
    }

    private class FakeAi : TripDescriptionRepository by unused() {
        var whatsNextCalls = 0
        val description = CompletableDeferred<String>()

        override suspend fun isAvailable(): Boolean = true
        override suspend fun generateDescription(trip: Trip, destinations: List<Destination>): String? =
            description.await()

        override suspend fun generateWhatsNext(
            trip: Trip,
            destinations: List<Destination>,
            now: ZonedDateTime,
            activities: List<Activity>,
        ): String? {
            whatsNextCalls++
            return "Pack your bags"
        }
    }
}
