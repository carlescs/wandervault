package cat.company.wandervault

import cat.company.wandervault.domain.model.Trip
import cat.company.wandervault.domain.repository.TripDocumentRepository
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
import cat.company.wandervault.ui.screens.ArchiveChange
import cat.company.wandervault.ui.screens.HomeViewModel
import cat.company.wandervault.ui.screens.TripFilter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModelTest {

    private val plain = Trip(1, "Plain")
    private val favorite = Trip(2, "Favorite", isFavorite = true)
    private val archived = Trip(3, "Archived", isArchived = true)
    private val trips = InMemoryTripRepository(plain, favorite, archived)
    private val images = FakeImageRepository()

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun viewModel() = HomeViewModel(
        getTrips = GetTripsUseCase(trips),
        getFavoriteTrips = GetFavoriteTripsUseCase(trips),
        getArchivedTrips = GetArchivedTripsUseCase(trips),
        saveTrip = SaveTripUseCase(trips),
        editTrip = EditTripUseCase(trips, images),
        copyImage = CopyImageToInternalStorageUseCase(images),
        deleteTrip = DeleteTripUseCase(trips, unused<TripDocumentRepository>(), images),
        toggleFavorite = ToggleFavoriteTripUseCase(trips),
        archiveTrip = ArchiveTripUseCase(trips),
        unarchiveTrip = UnarchiveTripUseCase(trips),
    )

    @Test
    fun `each filter lists its own trips`() {
        val viewModel = viewModel()
        fun shown(filter: TripFilter): List<Trip> {
            viewModel.onFilterChange(filter)
            assertEquals(filter, viewModel.uiState.value.filter)
            return viewModel.uiState.value.trips
        }

        assertFalse(viewModel.uiState.value.isLoading)
        assertEquals(listOf(plain, favorite), shown(TripFilter.ALL))
        assertEquals(listOf(favorite), shown(TripFilter.FAVORITES))
        assertEquals(listOf(archived), shown(TripFilter.ARCHIVED))
    }

    @Test
    fun `creating a trip opens it once and returns to the full list`() = runTest {
        val viewModel = viewModel()
        viewModel.onFilterChange(TripFilter.ARCHIVED)
        viewModel.onAddTripClick()
        viewModel.onAddTripTitleChange("New")

        viewModel.onSaveTrip()
        viewModel.onSaveTrip()

        assertEquals(4, viewModel.tripCreatedEvents.first())
        assertEquals(1, trips.items.value.count { it.title == "New" })
        assertEquals(TripFilter.ALL, viewModel.uiState.value.filter)
        assertFalse(viewModel.uiState.value.showAddTripDialog)
    }

    @Test
    fun `archiving and unarchiving can both be undone`() = runTest {
        val viewModel = viewModel()

        viewModel.onToggleArchived(plain)
        val archive = viewModel.archiveUndoEvents.first()
        assertEquals(ArchiveChange(1, isArchived = true), archive)
        assertEquals(true, trips.trip(1)?.isArchived)
        viewModel.onUndoArchiveChange(archive)
        assertEquals(false, trips.trip(1)?.isArchived)

        viewModel.onToggleArchived(archived)
        val unarchive = viewModel.archiveUndoEvents.first()
        assertEquals(false, trips.trip(3)?.isArchived)
        viewModel.onUndoArchiveChange(unarchive)
        assertEquals(true, trips.trip(3)?.isArchived)
    }

    @Test
    fun `an edited trip is saved and the dialog closes`() {
        val viewModel = viewModel()

        viewModel.onEditTripClick(plain)
        viewModel.onEditFormChange(viewModel.uiState.value.editForm!!.copy(title = "Renamed"))
        viewModel.onUpdateTrip()

        assertNull(viewModel.uiState.value.editForm)
        assertEquals("Renamed", trips.trip(1)?.title)
    }

    @Test
    fun `a blank title is not saved`() {
        val viewModel = viewModel()

        viewModel.onEditTripClick(plain)
        viewModel.onEditFormChange(viewModel.uiState.value.editForm!!.copy(title = " "))
        viewModel.onUpdateTrip()

        assertEquals("Plain", trips.trip(1)?.title)
    }
}
