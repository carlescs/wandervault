package cat.company.wandervault

import cat.company.wandervault.domain.model.DocumentExtractionResult
import cat.company.wandervault.domain.model.Trip
import cat.company.wandervault.domain.model.TripDocument
import cat.company.wandervault.domain.repository.ActivityRepository
import cat.company.wandervault.domain.repository.DestinationRepository
import cat.company.wandervault.domain.repository.DocumentSummaryRepository
import cat.company.wandervault.domain.repository.HotelRepository
import cat.company.wandervault.domain.repository.TransportRepository
import cat.company.wandervault.domain.repository.TripDocumentRepository
import cat.company.wandervault.domain.usecase.CopyDocumentToInternalStorageUseCase
import cat.company.wandervault.domain.usecase.GetDestinationsForTripUseCase
import cat.company.wandervault.domain.usecase.GetHotelForDestinationUseCase
import cat.company.wandervault.domain.usecase.GetOrCreateTransportForDestinationUseCase
import cat.company.wandervault.domain.usecase.GetRootDocumentsUseCase
import cat.company.wandervault.domain.usecase.GetTripUseCase
import cat.company.wandervault.domain.usecase.GetTripsUseCase
import cat.company.wandervault.domain.usecase.SaveActivityUseCase
import cat.company.wandervault.domain.usecase.SaveDocumentUseCase
import cat.company.wandervault.domain.usecase.SaveHotelUseCase
import cat.company.wandervault.domain.usecase.SaveTransportLegUseCase
import cat.company.wandervault.domain.usecase.SaveTripDescriptionUseCase
import cat.company.wandervault.domain.usecase.SaveTripUseCase
import cat.company.wandervault.domain.usecase.SummarizeDocumentUseCase
import cat.company.wandervault.domain.usecase.UpdateDestinationUseCase
import cat.company.wandervault.domain.usecase.UpdateDocumentUseCase
import cat.company.wandervault.domain.usecase.UpdateTransportLegUseCase
import cat.company.wandervault.ui.screens.ShareUiState
import cat.company.wandervault.ui.screens.ShareViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ShareViewModelTest {

    private val trips = InMemoryTripRepository()
    private val savedDocuments = mutableListOf<TripDocument>()

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun viewModel(): ShareViewModel {
        val documents = object : TripDocumentRepository by unused() {
            override suspend fun copyDocumentToInternalStorage(sourceUri: String): String = "file:///doc"
            override suspend fun saveDocument(document: TripDocument) {
                savedDocuments += document
            }
        }
        val summaries = object : DocumentSummaryRepository by unused() {
            override suspend fun extractDocumentInfo(
                fileUri: String,
                mimeType: String,
                tripYear: Int?,
                onDownloadProgress: ((bytesDownloaded: Long) -> Unit)?,
            ): DocumentExtractionResult? = null
        }
        val destinations = unused<DestinationRepository>()
        val transports = unused<TransportRepository>()
        val hotels = unused<HotelRepository>()
        return ShareViewModel(
            sourceUri = "content://ticket",
            mimeType = "application/pdf",
            documentName = "ticket.pdf",
            getTrips = GetTripsUseCase(trips),
            copyDocumentToInternalStorage = CopyDocumentToInternalStorageUseCase(documents),
            saveDocument = SaveDocumentUseCase(documents),
            updateDocument = UpdateDocumentUseCase(documents),
            getRootDocuments = GetRootDocumentsUseCase(documents),
            summarizeDocument = SummarizeDocumentUseCase(summaries),
            getTrip = GetTripUseCase(trips),
            saveTripDescription = SaveTripDescriptionUseCase(trips),
            getDestinationsForTrip = GetDestinationsForTripUseCase(destinations),
            getHotelForDestination = GetHotelForDestinationUseCase(hotels),
            saveHotel = SaveHotelUseCase(hotels),
            saveActivity = SaveActivityUseCase(unused<ActivityRepository>()),
            getOrCreateTransport = GetOrCreateTransportForDestinationUseCase(transports),
            saveTransportLeg = SaveTransportLegUseCase(transports),
            updateTransportLeg = UpdateTransportLegUseCase(transports),
            updateDestination = UpdateDestinationUseCase(destinations),
            saveTrip = SaveTripUseCase(trips),
        )
    }

    @Test
    fun `with no trips a new one can be created and gets the document`() {
        val viewModel = viewModel()
        assertTrue(viewModel.uiState.value is ShareUiState.TripSelection)

        viewModel.onCreateTrip("  Lisbon ")
        viewModel.onCreateTrip("Lisbon")

        assertEquals(listOf(Trip(1, "Lisbon")), trips.items.value)
        assertEquals(listOf(1), savedDocuments.map { it.tripId })
        assertEquals(ShareUiState.Done, viewModel.uiState.value)
    }

    @Test
    fun `a blank name creates nothing`() {
        val viewModel = viewModel()

        viewModel.onCreateTrip("  ")

        assertTrue(trips.items.value.isEmpty())
        assertTrue(viewModel.uiState.value is ShareUiState.TripSelection)
    }
}
