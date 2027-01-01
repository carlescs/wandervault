package cat.company.wandervault

import cat.company.wandervault.domain.model.Destination
import cat.company.wandervault.domain.model.DocumentExtractionResult
import cat.company.wandervault.domain.model.FlightInfo
import cat.company.wandervault.domain.model.FolderAssignment
import cat.company.wandervault.domain.model.Hotel
import cat.company.wandervault.domain.model.HotelInfo
import cat.company.wandervault.domain.model.OrganizationPlan
import cat.company.wandervault.domain.model.Transport
import cat.company.wandervault.domain.model.TransportLeg
import cat.company.wandervault.domain.model.TransportType
import cat.company.wandervault.domain.model.Trip
import cat.company.wandervault.domain.model.TripDocument
import cat.company.wandervault.domain.model.TripDocumentFolder
import cat.company.wandervault.domain.repository.DocumentSummaryRepository
import cat.company.wandervault.domain.repository.HotelRepository
import cat.company.wandervault.domain.usecase.AskDocumentQuestionUseCase
import cat.company.wandervault.domain.usecase.AutoOrganizeDocumentsUseCase
import cat.company.wandervault.domain.usecase.CopyDocumentToInternalStorageUseCase
import cat.company.wandervault.domain.usecase.DeleteDocumentUseCase
import cat.company.wandervault.domain.usecase.DeleteFolderUseCase
import cat.company.wandervault.domain.usecase.GetAllDocumentsForTripUseCase
import cat.company.wandervault.domain.usecase.GetAllFoldersForTripUseCase
import cat.company.wandervault.domain.usecase.GetDestinationsForTripUseCase
import cat.company.wandervault.domain.usecase.GetDocumentByIdUseCase
import cat.company.wandervault.domain.usecase.GetDocumentsInFolderUseCase
import cat.company.wandervault.domain.usecase.GetHotelForDestinationUseCase
import cat.company.wandervault.domain.usecase.GetHotelsForDestinationsUseCase
import cat.company.wandervault.domain.usecase.GetOrCreateTransportForDestinationUseCase
import cat.company.wandervault.domain.usecase.GetRootDocumentsUseCase
import cat.company.wandervault.domain.usecase.GetRootFoldersUseCase
import cat.company.wandervault.domain.usecase.GetSubFoldersUseCase
import cat.company.wandervault.domain.usecase.GetTripUseCase
import cat.company.wandervault.domain.usecase.SaveActivityUseCase
import cat.company.wandervault.domain.usecase.SaveDocumentUseCase
import cat.company.wandervault.domain.usecase.SaveFolderUseCase
import cat.company.wandervault.domain.usecase.SaveHotelUseCase
import cat.company.wandervault.domain.usecase.SaveTransportLegUseCase
import cat.company.wandervault.domain.usecase.SaveTripDescriptionUseCase
import cat.company.wandervault.domain.usecase.SearchTripsUseCase
import cat.company.wandervault.domain.usecase.SuggestDocumentNameUseCase
import cat.company.wandervault.domain.usecase.SummarizeDocumentUseCase
import cat.company.wandervault.domain.usecase.UpdateDestinationUseCase
import cat.company.wandervault.domain.usecase.UpdateDocumentUseCase
import cat.company.wandervault.domain.usecase.UpdateFolderUseCase
import cat.company.wandervault.domain.usecase.UpdateTransportLegUseCase
import cat.company.wandervault.ui.screens.AnalyzeDocumentUiState
import cat.company.wandervault.ui.screens.AutoOrganizeUiState
import cat.company.wandervault.ui.screens.ChatMessage
import cat.company.wandervault.ui.screens.DocumentChatUiState
import cat.company.wandervault.ui.screens.DocumentChatViewModel
import cat.company.wandervault.ui.screens.DocumentInfoUiState
import cat.company.wandervault.ui.screens.DocumentInfoViewModel
import cat.company.wandervault.ui.screens.DocumentsWriteError
import cat.company.wandervault.ui.screens.SearchViewModel
import cat.company.wandervault.ui.screens.SuggestNameUiState
import cat.company.wandervault.ui.screens.TripDocumentsUiState
import cat.company.wandervault.ui.screens.TripDocumentsViewModel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.IOException

/** Tests the ViewModels of the screens that show, search and analyze documents. */
class DocumentViewModelsTest {

    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    private val flights = TripDocumentFolder(1, 1, "Flights")
    private val returns = TripDocumentFolder(2, 1, "Return", parentFolderId = 1)
    private val ticket = TripDocument(1, 1, name = "ticket.pdf", uri = "file:///t", mimeType = "application/pdf")
    private val visa = TripDocument(2, 1, name = "visa.pdf", uri = "file:///v", mimeType = "application/pdf")
    private val documents = InMemoryDocumentRepository(listOf(ticket, visa), listOf(flights, returns))

    /** On-device AI whose answers are set by each test. */
    private class FakeAi : DocumentSummaryRepository {
        var extraction: DocumentExtractionResult? = null
        var plan: OrganizationPlan? = null
        var answer: suspend () -> String? = { null }

        override suspend fun isAvailable(): Boolean = true
        override suspend fun extractDocumentInfo(
            fileUri: String,
            mimeType: String,
            tripYear: Int?,
            onDownloadProgress: ((bytesDownloaded: Long) -> Unit)?,
        ) = extraction
        override suspend fun suggestDocumentName(
            fileUri: String,
            mimeType: String,
            onDownloadProgress: ((bytesDownloaded: Long) -> Unit)?,
        ) = answer()
        override suspend fun askQuestion(
            fileUri: String,
            mimeType: String,
            question: String,
            onDownloadProgress: ((bytesDownloaded: Long) -> Unit)?,
        ) = answer()
        override suspend fun suggestOrganization(
            documents: List<TripDocument>,
            existingFolderNames: List<String>,
            onDownloadProgress: ((bytesDownloaded: Long) -> Unit)?,
        ) = plan
    }

    private val ai = FakeAi()

    // ── Documents of a trip ──────────────────────────────────────────────────

    private fun documentsViewModel(repository: InMemoryDocumentRepository = documents) = TripDocumentsViewModel(
        tripId = 1,
        getRootFolders = GetRootFoldersUseCase(repository),
        getSubFolders = GetSubFoldersUseCase(repository),
        getDocumentsInFolder = GetDocumentsInFolderUseCase(repository),
        getRootDocuments = GetRootDocumentsUseCase(repository),
        saveFolder = SaveFolderUseCase(repository),
        updateFolder = UpdateFolderUseCase(repository),
        deleteFolder = DeleteFolderUseCase(repository),
        saveDocument = SaveDocumentUseCase(repository),
        updateDocument = UpdateDocumentUseCase(repository),
        deleteDocument = DeleteDocumentUseCase(repository),
        copyDocumentToInternalStorage = CopyDocumentToInternalStorageUseCase(repository),
        getAllFoldersForTrip = GetAllFoldersForTripUseCase(repository),
        getAllDocumentsForTrip = GetAllDocumentsForTripUseCase(repository),
        suggestDocumentName = SuggestDocumentNameUseCase(ai),
        autoOrganizeDocuments = AutoOrganizeDocumentsUseCase(ai),
    )

    private val TripDocumentsViewModel.state get() = uiState.value as TripDocumentsUiState.Success

    @Test
    fun `new files go into the open folder`() {
        val viewModel = documentsViewModel()
        assertEquals(listOf(ticket, visa), viewModel.state.documents)

        viewModel.openFolder(flights)
        viewModel.addDocument(" pass.pdf ", "content://pass", "application/pdf")

        assertEquals(listOf(returns), viewModel.state.folders)
        assertEquals(
            TripDocument(3, 1, 1, "pass.pdf", "file:///copied", "application/pdf"),
            viewModel.state.documents.single(),
        )
        viewModel.navigateUp()
        assertEquals(listOf(ticket, visa), viewModel.state.documents)
    }

    @Test
    fun `failures to write are shown`() {
        val viewModel = documentsViewModel()
        viewModel.createFolder("Flights")
        assertEquals(DocumentsWriteError.DuplicateName, viewModel.state.writeError)
        viewModel.clearError()
        assertNull(viewModel.state.writeError)

        val fullDisk = documentsViewModel(InMemoryDocumentRepository(copyResult = null))
        fullDisk.addDocument("a", "content://a", "x")
        assertEquals(DocumentsWriteError.Generic, fullDisk.state.writeError)
        assertTrue(fullDisk.state.documents.isEmpty())
    }

    @Test
    fun `a folder can't be moved into itself, but the rest of the selection is`() {
        val viewModel = documentsViewModel()
        viewModel.selectAll()

        viewModel.moveSelectedItems(targetFolderId = returns.id)

        assertEquals(listOf(2, 2), documents.documents.value.map { it.folderId })
        assertNull(documents.folders.value.first { it.id == flights.id }.parentFolderId)
        assertEquals(DocumentsWriteError.Generic, viewModel.state.writeError)
        assertTrue(viewModel.state.selectedDocumentIds.isEmpty())
    }

    @Test
    fun `only what is selected is deleted`() {
        val viewModel = documentsViewModel()
        viewModel.toggleDocumentSelection(ticket)
        viewModel.toggleDocumentSelection(visa)
        viewModel.toggleDocumentSelection(visa)

        viewModel.deleteSelectedDocuments()

        assertEquals(listOf(visa), documents.documents.value)
        assertEquals(2, documents.folders.value.size)
    }

    @Test
    fun `organizing reuses a folder that exists and asks first`() {
        ai.plan = OrganizationPlan(
            listOf(FolderAssignment("flights", listOf(ticket)), FolderAssignment("Visas", listOf(visa))),
        )
        val viewModel = documentsViewModel()

        viewModel.requestAutoOrganize()
        val ready = viewModel.state.autoOrganizeState as AutoOrganizeUiState.ReadyToConfirm
        assertTrue(documents.documents.value.all { it.folderId == null })

        viewModel.applyOrganization(ready.plan)
        assertEquals(listOf("Flights", "Return", "Visas"), documents.folders.value.map { it.name })
        assertEquals(listOf(1, 3), documents.documents.value.map { it.folderId })
    }

    @Test
    fun `a suggested name is made unique, and cancelling leaves no error`() {
        val viewModel = documentsViewModel()
        ai.answer = { "visa.pdf" }
        viewModel.requestSuggestName("file:///t", "application/pdf", excludeName = "ticket.pdf")
        assertEquals(SuggestNameUiState.Success("visa.pdf 2"), viewModel.suggestNameState.value)

        ai.answer = { CompletableDeferred<String>().await() }
        viewModel.requestSuggestName("file:///t", "application/pdf")
        assertEquals(SuggestNameUiState.Loading, viewModel.suggestNameState.value)
        viewModel.clearSuggestName()
        assertNull(viewModel.suggestNameState.value)
    }

    // ── Questions about a document ───────────────────────────────────────────

    @Test
    fun `answers and failures are added to the conversation`() = runTest {
        val viewModel = DocumentChatViewModel(1, GetDocumentByIdUseCase(documents), AskDocumentQuestionUseCase(ai))
        backgroundScope.launch { viewModel.uiState.collect {} }
        testScheduler.runCurrent()

        val pending = CompletableDeferred<String>()
        ai.answer = { pending.await() }
        viewModel.sendMessage("Which gate?")
        viewModel.sendMessage("Ignored while thinking")
        assertTrue((viewModel.uiState.value as DocumentChatUiState.Success).isThinking)
        pending.complete("B12")

        ai.answer = { throw IOException("busy") }
        viewModel.sendMessage("When?")

        val state = viewModel.uiState.value as DocumentChatUiState.Success
        assertEquals(
            listOf(
                ChatMessage.UserMessage("Which gate?"),
                ChatMessage.AiMessage("B12"),
                ChatMessage.UserMessage("When?"),
                ChatMessage.ErrorMessage("busy"),
            ),
            state.messages,
        )
        assertEquals(false, state.isThinking)
    }

    // ── Search ───────────────────────────────────────────────────────────────

    @Test
    fun `search results follow the query`() = runTest {
        val viewModel = SearchViewModel(
            SearchTripsUseCase(
                InMemoryTripRepository(Trip(1, "Italy")),
                InMemoryItinerary(Destination(1, 1, "Rome", 0)),
                documents,
            ),
        )
        backgroundScope.launch { viewModel.results.collect {} }
        testScheduler.runCurrent()
        assertEquals(true, viewModel.results.value?.isEmpty)

        viewModel.onQueryChange("visa")
        testScheduler.runCurrent()

        assertEquals("visa", viewModel.query.value)
        assertEquals(listOf(visa), viewModel.results.value?.documents?.map { it.document })
    }

    // ── Analysis of a document ───────────────────────────────────────────────

    private val trips = InMemoryTripRepository(Trip(1, "Italy"))
    private val leg = TransportLeg(1, 10, TransportType.FLIGHT, flightNumber = "IB1")
    private val itinerary = InMemoryItinerary(
        Destination(1, 1, "Madrid", 0, transport = Transport(10, 1, listOf(leg))),
        Destination(2, 1, "Rome", 1),
        Destination(3, 1, "Madrid", 2),
    )
    private val hotel = MutableStateFlow<Hotel?>(null)
    private val hotels = object : HotelRepository by unused() {
        override fun getHotelForDestination(destinationId: Int): Flow<Hotel?> = hotel
        override suspend fun getHotelsForDestinations(destinationIds: List<Int>): Map<Int, Hotel> = emptyMap()
        override suspend fun saveHotel(hotel: Hotel) {
            this@DocumentViewModelsTest.hotel.value = hotel
        }
    }

    private suspend fun TestScope.infoViewModel() = DocumentInfoViewModel(
        documentId = 1,
        getDocumentById = GetDocumentByIdUseCase(documents),
        getAllFoldersForTrip = GetAllFoldersForTripUseCase(documents),
        summarizeDocument = SummarizeDocumentUseCase(ai),
        updateDocument = UpdateDocumentUseCase(documents),
        getTrip = GetTripUseCase(trips),
        saveTripDescription = SaveTripDescriptionUseCase(trips),
        getDestinationsForTrip = GetDestinationsForTripUseCase(itinerary),
        getHotelForDestination = GetHotelForDestinationUseCase(hotels),
        getHotelsForDestinations = GetHotelsForDestinationsUseCase(hotels),
        saveHotel = SaveHotelUseCase(hotels),
        updateTransportLeg = UpdateTransportLegUseCase(itinerary),
        updateDestination = UpdateDestinationUseCase(itinerary),
        getOrCreateTransport = GetOrCreateTransportForDestinationUseCase(itinerary),
        saveTransportLeg = SaveTransportLegUseCase(itinerary),
        saveActivity = SaveActivityUseCase(unused()),
    ).also { viewModel ->
        backgroundScope.launch { viewModel.uiState.collect {} }
        // The file size is read on another thread.
        viewModel.uiState.first { it is DocumentInfoUiState.Success }
    }

    private suspend fun DocumentInfoViewModel.step(matches: (AnalyzeDocumentUiState?) -> Boolean) =
        (uiState.first { it is DocumentInfoUiState.Success && matches(it.analyzeState) } as DocumentInfoUiState.Success)
            .analyzeState

    @Test
    fun `each change found in a document is confirmed before it is saved`() = runTest {
        ai.extraction = DocumentExtractionResult(
            summary = "Trip to Rome",
            relevantTripInfo = "A week in Rome",
            flightInfoList = listOf(FlightInfo(flightNumber = "ib1", bookingReference = "ABC")),
            hotelInfoList = listOf(HotelInfo(name = "Hotel Roma")),
        )
        val viewModel = infoViewModel()

        viewModel.analyzeDocument()
        viewModel.step { it is AnalyzeDocumentUiState.FlightConfirm }
        assertEquals(leg, itinerary.legs(1).single())
        viewModel.onFlightConfirmed()

        viewModel.step { it is AnalyzeDocumentUiState.HotelDestinationSelection }
        assertEquals("ABC", itinerary.legs(1).single().reservationConfirmationNumber)
        assertEquals(1, itinerary.legs(1).single().sourceDocumentId)
        viewModel.onHotelDestinationSelected(itinerary.destination(2))
        viewModel.step { it is AnalyzeDocumentUiState.HotelConfirm }
        assertNull(hotel.value)
        viewModel.skipCurrentAnalysisItem()

        viewModel.step { it is AnalyzeDocumentUiState.TripInfoConfirm }
        viewModel.onTripInfoConfirmed()
        viewModel.step { it == null }

        assertNull(hotel.value)
        assertEquals("A week in Rome", trips.trip(1)?.aiDescription)
        assertEquals("Trip to Rome", documents.documents.value.first { it.id == 1 }.summary)
    }

    @Test
    fun `looking for trip updates keeps the description`() = runTest {
        documents.updateDocument(ticket.copy(summary = "Mine"))
        ai.extraction = DocumentExtractionResult(summary = "New")
        val viewModel = infoViewModel()

        viewModel.analyzeDocumentForTripUpdates()
        viewModel.step { it == null }
        assertEquals("Mine", documents.documents.value.first { it.id == 1 }.summary)

        ai.extraction = null
        viewModel.analyzeDocument()
        viewModel.step { it == AnalyzeDocumentUiState.Unavailable }
        assertEquals("Mine", documents.documents.value.first { it.id == 1 }.summary)
    }
}
