package cat.company.wandervault

import cat.company.wandervault.domain.model.Activity
import cat.company.wandervault.domain.model.Destination
import cat.company.wandervault.domain.model.Transport
import cat.company.wandervault.domain.model.TransportLeg
import cat.company.wandervault.domain.model.TransportType
import cat.company.wandervault.domain.model.Trip
import cat.company.wandervault.domain.repository.ActivityRepository
import cat.company.wandervault.domain.repository.AppPreferencesRepository
import cat.company.wandervault.domain.repository.DestinationRepository
import cat.company.wandervault.domain.repository.TransportRepository
import cat.company.wandervault.domain.repository.TripRepository
import cat.company.wandervault.domain.usecase.DeleteDestinationUseCase
import cat.company.wandervault.domain.usecase.DeleteTransportUseCase
import cat.company.wandervault.domain.usecase.GetActivitiesForTripUseCase
import cat.company.wandervault.domain.usecase.GetDefaultZoneIdUseCase
import cat.company.wandervault.domain.usecase.GetDestinationsForTripUseCase
import cat.company.wandervault.domain.usecase.SaveDestinationUseCase
import cat.company.wandervault.domain.usecase.UpdateDestinationUseCase
import cat.company.wandervault.ui.screens.ItineraryViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

@OptIn(ExperimentalCoroutinesApi::class)
class ItineraryViewModelTest {

    private val tokyo = ZoneId.of("Asia/Tokyo")
    private val paris = ZoneId.of("Europe/Paris")

    private fun day(day: Int): ZonedDateTime = ZonedDateTime.of(2030, 6, day, 9, 0, 0, 0, paris)

    private fun transportFrom(id: Int) = Transport(
        id = id * 10,
        destinationId = id,
        legs = listOf(TransportLeg(transportId = id * 10, type = TransportType.TRAIN)),
    )

    private val a = Destination(1, 1, "A", 0, departureDateTime = day(1), transport = transportFrom(1))
    private val b = Destination(2, 1, "B", 1, day(1), day(3), transportFrom(2))
    private val c = Destination(3, 1, "C", 2, day(3), day(5), transportFrom(3))
    private val d = Destination(4, 1, "D", 3, arrivalDateTime = day(5))

    private val museum = Activity(id = 1, destinationId = 2, title = "Museum")
    private val destinations = FakeDestinationRepository(listOf(a, b, c, d))
    private val transports = FakeTransportRepository()

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun viewModel(tripZone: String? = null) = ItineraryViewModel(
        tripId = 1,
        getDestinationsForTrip = GetDestinationsForTripUseCase(destinations),
        saveDestination = SaveDestinationUseCase(destinations),
        updateDestination = UpdateDestinationUseCase(destinations),
        deleteDestination = DeleteDestinationUseCase(destinations),
        deleteTransport = DeleteTransportUseCase(transports),
        getDefaultZoneId = GetDefaultZoneIdUseCase(FakeTripRepository(tripZone), FakePreferences(null)),
        getActivitiesForTrip = GetActivitiesForTripUseCase(
            object : ActivityRepository by unused() {
                override fun getActivitiesForTrip(tripId: Int): Flow<List<Activity>> = flowOf(listOf(museum))
            },
        ),
    )

    @Test
    fun `activities are exposed for the calendar`() {
        assertEquals(listOf(museum), viewModel().uiState.value.activities)
    }

    private fun order() = destinations.items.value.sortedBy { it.position }.map { it.name }

    @Test
    fun `moving between middle positions applies at once and keeps all data`() {
        val viewModel = viewModel()

        viewModel.onMoveDestinationDown(b)

        assertNull(viewModel.uiState.value.pendingMove)
        assertEquals(listOf("A", "C", "B", "D"), order())
        val movedB = destinations.items.value.first { it.id == b.id }
        assertEquals(b.copy(position = 2), movedB)
        assertTrue(transports.deleted.isEmpty())
    }

    @Test
    fun `moving to last place asks first and changes nothing when dismissed`() {
        val viewModel = viewModel()

        viewModel.onMoveDestinationDown(c)

        val move = viewModel.uiState.value.pendingMove
        assertNotNull(move)
        assertTrue(move!!.losesDeparture && move.losesTransport && !move.losesArrival)

        viewModel.onDismissMoveDialog()

        assertNull(viewModel.uiState.value.pendingMove)
        assertEquals(listOf(a, b, c, d), destinations.items.value)
        assertTrue(transports.deleted.isEmpty())
    }

    @Test
    fun `moving the last stop up warns about the stop it displaces and applies on confirm`() {
        val viewModel = viewModel()

        viewModel.onMoveDestinationUp(d)
        assertEquals("C", viewModel.uiState.value.pendingMove?.movingDown?.name)
        viewModel.onConfirmMove()

        assertNull(viewModel.uiState.value.pendingMove)
        assertEquals(listOf("A", "B", "D", "C"), order())
        assertNull(destinations.items.value.first { it.id == c.id }.departureDateTime)
        assertEquals(listOf(c.transport), transports.deleted)
    }

    @Test
    fun `moving to first place asks before clearing the arrival`() {
        val viewModel = viewModel()

        viewModel.onMoveDestinationUp(b)

        assertTrue(viewModel.uiState.value.pendingMove!!.losesArrival)
        assertEquals(listOf("A", "B", "C", "D"), order())
        viewModel.onConfirmMove()
        assertEquals(listOf("B", "A", "C", "D"), order())
        assertNull(destinations.items.value.first { it.id == b.id }.arrivalDateTime)
    }

    @Test
    fun `moving past either end does nothing`() {
        val viewModel = viewModel()

        viewModel.onMoveDestinationUp(a)
        viewModel.onMoveDestinationDown(d)

        assertNull(viewModel.uiState.value.pendingMove)
        assertEquals(listOf(a, b, c, d), destinations.items.value)
    }

    @Test
    fun `trip timezone is exposed as the default for new dates`() {
        assertEquals(tokyo, viewModel(tripZone = "Asia/Tokyo").uiState.value.defaultZoneId)
    }

    @Test
    fun `default timezone falls back from trip to app to device`() = runTest {
        suspend fun resolve(trip: String?, app: String?) =
            GetDefaultZoneIdUseCase(FakeTripRepository(trip), FakePreferences(app)) { paris }(1).first()

        assertEquals(tokyo, resolve("Asia/Tokyo", "Europe/London"))
        assertEquals(ZoneId.of("Europe/London"), resolve(null, "Europe/London"))
        assertEquals(paris, resolve(null, null))
        assertEquals(paris, resolve("Not/AZone", null))
    }

    private class FakeDestinationRepository(initial: List<Destination>) : DestinationRepository {
        val items = MutableStateFlow(initial)

        override fun getDestinationById(id: Int): Flow<Destination?> =
            items.map { list -> list.find { it.id == id } }

        override fun getDestinationByTripAndPosition(tripId: Int, position: Int): Flow<Destination?> =
            items.map { list -> list.find { it.position == position } }

        override fun getDestinationsForTrip(tripId: Int): Flow<List<Destination>> =
            items.map { list -> list.sortedBy { it.position } }

        override fun getArrivalTransportForDestination(destinationId: Int): Flow<Transport?> = flowOf(null)

        override suspend fun saveDestination(destination: Destination) = items.update { it + destination }

        override suspend fun updateDestination(destination: Destination) =
            items.update { list -> list.map { if (it.id == destination.id) destination else it } }

        override suspend fun deleteDestination(destination: Destination) =
            items.update { list -> list.filter { it.id != destination.id } }
    }

    private class FakeTransportRepository : TransportRepository {
        val deleted = mutableListOf<Transport>()

        override suspend fun getOrCreateTransportForDestination(destinationId: Int): Int = 0
        override suspend fun deleteTransport(transport: Transport) {
            deleted += transport
        }
        override suspend fun saveTransportLeg(leg: TransportLeg) = Unit
        override suspend fun updateTransportLeg(leg: TransportLeg) = Unit
        override suspend fun deleteTransportLeg(leg: TransportLeg) = Unit
    }

    private class FakeTripRepository(private val zone: String?) : TripRepository {
        override fun getTrips(): Flow<List<Trip>> = flowOf(emptyList())
        override fun getFavoriteTrips(): Flow<List<Trip>> = flowOf(emptyList())
        override fun getArchivedTrips(): Flow<List<Trip>> = flowOf(emptyList())
        override fun getTripById(id: Int): Flow<Trip?> = flowOf(Trip(id, "Trip", defaultTimezone = zone))
        override suspend fun saveTrip(trip: Trip): Int = trip.id
        override suspend fun updateTrip(trip: Trip) = Unit
        override suspend fun toggleFavoriteTrip(tripId: Int) = Unit
        override suspend fun archiveTrip(tripId: Int) = Unit
        override suspend fun unarchiveTrip(tripId: Int) = Unit
        override suspend fun deleteTrip(trip: Trip) = Unit
        override suspend fun updateTripWhatsNext(tripId: Int, nextStep: String?, nextStepDeadline: ZonedDateTime?) = Unit
    }

    private class FakePreferences(private val zone: String?) : AppPreferencesRepository {
        override fun getDefaultTimezone(): String? = zone
        override fun setDefaultTimezone(zoneId: String?) = Unit
        override fun getAiLanguage(): String? = null
        override fun setAiLanguage(languageTag: String?) = Unit
        override fun getAiEnabled(): Boolean = true
        override fun setAiEnabled(enabled: Boolean) = Unit
        override fun getNotificationsEnabled(): Boolean = true
        override fun setNotificationsEnabled(enabled: Boolean) = Unit
    }
}
