package cat.company.wandervault

import cat.company.wandervault.domain.model.Destination
import cat.company.wandervault.domain.model.Transport
import cat.company.wandervault.domain.model.TransportLeg
import cat.company.wandervault.domain.model.TransportType
import cat.company.wandervault.domain.model.Trip
import cat.company.wandervault.domain.repository.TextRecognitionRepository
import cat.company.wandervault.domain.usecase.DeleteTransportLegUseCase
import cat.company.wandervault.domain.usecase.DeleteTransportUseCase
import cat.company.wandervault.domain.usecase.GetDefaultZoneIdUseCase
import cat.company.wandervault.domain.usecase.GetDestinationByIdUseCase
import cat.company.wandervault.domain.usecase.GetDocumentByIdUseCase
import cat.company.wandervault.domain.usecase.GetNextDestinationUseCase
import cat.company.wandervault.domain.usecase.GetOrCreateTransportForDestinationUseCase
import cat.company.wandervault.domain.usecase.SaveTransportLegUseCase
import cat.company.wandervault.domain.usecase.ScanTravelDocumentUseCase
import cat.company.wandervault.domain.usecase.UpdateDestinationUseCase
import cat.company.wandervault.domain.usecase.UpdateTransportLegUseCase
import cat.company.wandervault.ui.screens.DocumentScanUiState
import cat.company.wandervault.ui.screens.TransportDetailUiState
import cat.company.wandervault.ui.screens.TransportDetailViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.time.ZoneOffset
import java.time.ZonedDateTime

@OptIn(ExperimentalCoroutinesApi::class)
class TransportDetailViewModelTest {

    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    private val noon = ZonedDateTime.of(2030, 6, 1, 12, 0, 0, 0, ZoneOffset.UTC)
    private val train = TransportLeg(1, 10, TransportType.TRAIN, 0, stopName = "Lyon", sourceDocumentId = 5)
    private val flight = TransportLeg(2, 10, TransportType.FLIGHT, 1, flightNumber = "IB1")
    private val itinerary = InMemoryItinerary(
        Destination(1, 1, "Paris", 0, transport = Transport(10, 1, listOf(train, flight))),
        Destination(2, 1, "Rome", 1),
    )
    private var recognizedText: String? = null

    private fun viewModel(destinationId: Int = 1) = TransportDetailViewModel(
        getDestinationById = GetDestinationByIdUseCase(itinerary),
        getOrCreateTransport = GetOrCreateTransportForDestinationUseCase(itinerary),
        getNextDestination = GetNextDestinationUseCase(itinerary),
        saveTransportLeg = SaveTransportLegUseCase(itinerary),
        updateTransportLeg = UpdateTransportLegUseCase(itinerary),
        deleteTransportLeg = DeleteTransportLegUseCase(itinerary),
        deleteTransport = DeleteTransportUseCase(itinerary),
        updateDestination = UpdateDestinationUseCase(itinerary),
        getDocumentById = GetDocumentByIdUseCase(InMemoryDocumentRepository()),
        scanTravelDocument = ScanTravelDocumentUseCase(
            object : TextRecognitionRepository {
                override suspend fun recognizeText(imageUri: String): String? = recognizedText
            },
        ),
        getDefaultZoneId = GetDefaultZoneIdUseCase(InMemoryTripRepository(Trip(1, "Trip")), FakeAppPreferences()),
    ).apply { loadDestination(destinationId) }

    private val TransportDetailViewModel.legs get() = (uiState.value as TransportDetailUiState.Success).legs

    @Test
    fun `edits are saved after a pause and keep the other details`() = runTest {
        val viewModel = viewModel()

        viewModel.onCompanyChange(0, " SNCF ")
        assertNull(itinerary.legs(1)[0].company)
        advanceUntilIdle()

        assertEquals(listOf(train.copy(company = "SNCF"), flight), itinerary.legs(1))
    }

    @Test
    fun `saving twice doesn't add a new leg twice`() = runTest {
        val viewModel = viewModel()

        viewModel.onAddLeg()
        viewModel.onSave()
        viewModel.onSave()
        viewModel.onFlightNumberChange(2, "IB2")
        advanceUntilIdle()

        assertEquals(listOf(null, "IB1", "IB2"), itinerary.legs(1).map { it.flightNumber })
        assertEquals(TransportType.FLIGHT, itinerary.legs(1).last().type)
    }

    @Test
    fun `legs can be moved and removed`() = runTest {
        val viewModel = viewModel()

        viewModel.onMoveLegDown(0)
        advanceUntilIdle()
        assertEquals(listOf(2, 1), itinerary.legs(1).map { it.id })

        viewModel.onRemoveLeg(0)
        advanceUntilIdle()
        assertEquals(listOf(1), itinerary.legs(1).map { it.id })

        viewModel.onRemoveLeg(0)
        advanceUntilIdle()
        assertNull(itinerary.destination(1).transport)
    }

    @Test
    fun `the first departure and the last arrival also change the stops`() = runTest {
        val viewModel = viewModel()

        viewModel.onDepartureDateTimeChange(0, noon)
        viewModel.onArrivalDateTimeChange(0, noon.plusHours(2))
        viewModel.onDepartureDateTimeChange(1, noon.plusHours(3))
        viewModel.onArrivalDateTimeChange(1, noon.plusHours(5))
        advanceUntilIdle()

        assertEquals(noon, itinerary.destination(1).departureDateTime)
        assertEquals(noon.plusHours(5), itinerary.destination(2).arrivalDateTime)
        assertEquals(listOf(noon, noon.plusHours(3)), itinerary.legs(1).map { it.departureDateTime })
    }

    @Test
    fun `only one leg is the default`() = runTest {
        val viewModel = viewModel()

        viewModel.onSetDefaultLeg(0)
        viewModel.onSetDefaultLeg(1)
        advanceUntilIdle()

        assertEquals(listOf(false, true), itinerary.legs(1).map { it.isDefault })
    }

    @Test
    fun `scanned details are only used once confirmed, and blanks change nothing`() = runTest {
        val viewModel = viewModel()
        viewModel.onScanDocument("file:///scan")
        assertEquals(DocumentScanUiState.NothingFound, viewModel.scanState.value)

        recognizedText = "Flight: IB1\nBooking reference: ABC123"
        viewModel.onScanDocument("file:///scan")
        assertTrue(viewModel.scanState.value is DocumentScanUiState.Review)
        assertEquals("", viewModel.legs[1].confirmationNumber)

        viewModel.onApplyScannedTransport(legIndex = 1, flightNumber = "", confirmationNumber = "ABC123", company = "")
        advanceUntilIdle()

        assertEquals(DocumentScanUiState.Idle, viewModel.scanState.value)
        assertEquals(flight.copy(reservationConfirmationNumber = "ABC123"), itinerary.legs(1)[1])
    }

    @Test
    fun `an unknown destination is an error`() {
        assertEquals(TransportDetailUiState.Error, viewModel(destinationId = 99).uiState.value)
    }
}
