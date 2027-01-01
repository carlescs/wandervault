package cat.company.wandervault

import cat.company.wandervault.domain.model.Destination
import cat.company.wandervault.domain.model.Transport
import cat.company.wandervault.domain.model.TransportLeg
import cat.company.wandervault.domain.model.Trip
import cat.company.wandervault.domain.model.TripDocument
import cat.company.wandervault.domain.model.TripDocumentFolder
import cat.company.wandervault.domain.repository.AppPreferencesRepository
import cat.company.wandervault.domain.repository.DestinationRepository
import cat.company.wandervault.domain.repository.ImageRepository
import cat.company.wandervault.domain.repository.TransportRepository
import cat.company.wandervault.domain.repository.TripDocumentRepository
import cat.company.wandervault.domain.repository.TripRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import java.lang.reflect.Proxy
import java.time.ZonedDateTime

/** In-memory [TripRepository] with the same filtering rules as the database queries. */
internal class InMemoryTripRepository(vararg initial: Trip) : TripRepository {
    val items = MutableStateFlow(initial.toList())

    fun trip(id: Int): Trip? = items.value.find { it.id == id }

    override fun getTrips(): Flow<List<Trip>> = items.map { list -> list.filter { !it.isArchived } }
    override fun getFavoriteTrips(): Flow<List<Trip>> =
        items.map { list -> list.filter { it.isFavorite && !it.isArchived } }
    override fun getArchivedTrips(): Flow<List<Trip>> = items.map { list -> list.filter { it.isArchived } }
    override fun getTripById(id: Int): Flow<Trip?> = items.map { list -> list.find { it.id == id } }

    override suspend fun saveTrip(trip: Trip): Int {
        val id = (items.value.maxOfOrNull { it.id } ?: 0) + 1
        items.update { it + trip.copy(id = id) }
        return id
    }

    override suspend fun updateTrip(trip: Trip) = change(trip.id) { trip }
    override suspend fun toggleFavoriteTrip(tripId: Int) = change(tripId) { it.copy(isFavorite = !it.isFavorite) }
    override suspend fun archiveTrip(tripId: Int) = change(tripId) { it.copy(isArchived = true) }
    override suspend fun unarchiveTrip(tripId: Int) = change(tripId) { it.copy(isArchived = false) }
    override suspend fun deleteTrip(trip: Trip) = items.update { list -> list.filter { it.id != trip.id } }
    override suspend fun updateTripWhatsNext(tripId: Int, nextStep: String?, nextStepDeadline: ZonedDateTime?) =
        change(tripId) { it.copy(nextStep = nextStep, nextStepDeadline = nextStepDeadline) }

    private fun change(id: Int, transform: (Trip) -> Trip) =
        items.update { list -> list.map { if (it.id == id) transform(it) else it } }
}

/** [ImageRepository] that records deletions and "copies" to [copyResult]. */
internal class FakeImageRepository(private val copyResult: String? = "file:///copied") : ImageRepository {
    val deleted = mutableListOf<String>()

    override suspend fun copyToInternalStorage(sourceUri: String): String? = copyResult
    override suspend fun deleteFromInternalStorage(fileUri: String) {
        deleted += fileUri
    }
}

/** [AppPreferencesRepository] that keeps the preferences in memory. */
internal class FakeAppPreferences(
    private var defaultTimezone: String? = null,
    private var aiLanguage: String? = null,
    private var notificationsEnabled: Boolean = true,
    appLock: Boolean = false,
) : AppPreferencesRepository {
    private var aiEnabled = true
    override val appLockEnabled = MutableStateFlow(appLock)

    override fun getDefaultTimezone(): String? = defaultTimezone
    override fun setDefaultTimezone(zoneId: String?) {
        defaultTimezone = zoneId
    }
    override fun getAiLanguage(): String? = aiLanguage
    override fun setAiLanguage(languageTag: String?) {
        aiLanguage = languageTag
    }
    override fun getAiEnabled(): Boolean = aiEnabled
    override fun setAiEnabled(enabled: Boolean) {
        aiEnabled = enabled
    }
    override fun getNotificationsEnabled(): Boolean = notificationsEnabled
    override fun setNotificationsEnabled(enabled: Boolean) {
        notificationsEnabled = enabled
    }
    override fun setAppLockEnabled(enabled: Boolean) {
        appLockEnabled.value = enabled
    }
}

/** In-memory destinations together with their transport, which is stored inside them. */
internal class InMemoryItinerary(vararg initial: Destination) :
    DestinationRepository by unused(),
    TransportRepository {
    val items = MutableStateFlow(initial.toList())

    fun destination(id: Int): Destination = items.value.first { it.id == id }
    fun legs(destinationId: Int): List<TransportLeg> =
        destination(destinationId).transport?.legs.orEmpty().sortedBy { it.position }

    override fun getDestinationById(id: Int): Flow<Destination?> = items.map { list -> list.find { it.id == id } }
    override fun getDestinationByTripAndPosition(tripId: Int, position: Int): Flow<Destination?> =
        items.map { list -> list.find { it.tripId == tripId && it.position == position } }
    override fun getDestinationsForTrip(tripId: Int): Flow<List<Destination>> =
        items.map { list -> list.filter { it.tripId == tripId }.sortedBy { it.position } }
    override fun getArrivalTransportForDestination(destinationId: Int): Flow<Transport?> = items.map { null }

    // Like the database, which has no transport column, this leaves the transport alone.
    override suspend fun updateDestination(destination: Destination) =
        change(destination.id) { destination.copy(transport = it.transport) }

    override suspend fun getOrCreateTransportForDestination(destinationId: Int): Int {
        change(destinationId) {
            it.copy(transport = it.transport ?: Transport(id = destinationId * 10, destinationId = destinationId))
        }
        return destination(destinationId).transport!!.id
    }

    override suspend fun deleteTransport(transport: Transport) =
        change(transport.destinationId) { it.copy(transport = null) }

    override suspend fun saveTransportLeg(leg: TransportLeg) {
        val id = (items.value.flatMap { it.transport?.legs.orEmpty() }.maxOfOrNull { it.id } ?: 0) + 1
        changeLegs(leg.transportId) { it + leg.copy(id = id) }
    }

    override suspend fun updateTransportLeg(leg: TransportLeg) =
        changeLegs(leg.transportId) { legs -> legs.map { if (it.id == leg.id) leg else it } }

    override suspend fun deleteTransportLeg(leg: TransportLeg) =
        changeLegs(leg.transportId) { legs -> legs.filter { it.id != leg.id } }

    private fun change(id: Int, transform: (Destination) -> Destination) =
        items.update { list -> list.map { if (it.id == id) transform(it) else it } }

    private fun changeLegs(transportId: Int, transform: (List<TransportLeg>) -> List<TransportLeg>) =
        items.update { list ->
            list.map { destination ->
                val transport = destination.transport?.takeIf { it.id == transportId } ?: return@map destination
                val legs = transform(transport.legs).sortedBy { it.position }
                destination.copy(transport = transport.copy(legs = legs))
            }
        }
}

/** In-memory [TripDocumentRepository]. "Copies" files to [copyResult]. */
internal class InMemoryDocumentRepository(
    documents: List<TripDocument> = emptyList(),
    folders: List<TripDocumentFolder> = emptyList(),
    private val copyResult: String? = "file:///copied",
) : TripDocumentRepository by unused() {
    val documents = MutableStateFlow(documents)
    val folders = MutableStateFlow(folders)

    override fun getDocumentById(id: Int): Flow<TripDocument?> = documents.map { list -> list.find { it.id == id } }
    override fun getRootFolders(tripId: Int) =
        folders.map { list -> list.filter { it.tripId == tripId && it.parentFolderId == null } }
    override fun getSubFolders(parentFolderId: Int) =
        folders.map { list -> list.filter { it.parentFolderId == parentFolderId } }
    override fun getDocumentsInFolder(folderId: Int) =
        documents.map { list -> list.filter { it.folderId == folderId } }
    override fun getRootDocuments(tripId: Int) =
        documents.map { list -> list.filter { it.tripId == tripId && it.folderId == null } }
    override fun getAllFoldersForTrip(tripId: Int) = folders.map { list -> list.filter { it.tripId == tripId } }
    override fun getAllDocumentsForTrip(tripId: Int) = documents.map { list -> list.filter { it.tripId == tripId } }

    override suspend fun saveFolder(folder: TripDocumentFolder) {
        // The same check as the real repository.
        require(folders.value.none { it.parentFolderId == folder.parentFolderId && it.name == folder.name })
        folders.update { list -> list + folder.copy(id = (list.maxOfOrNull { it.id } ?: 0) + 1) }
    }
    override suspend fun updateFolder(folder: TripDocumentFolder) =
        folders.update { list -> list.map { if (it.id == folder.id) folder else it } }
    override suspend fun deleteFolder(folder: TripDocumentFolder) =
        folders.update { list -> list.filter { it.id != folder.id } }
    override suspend fun saveDocument(document: TripDocument) =
        documents.update { list -> list + document.copy(id = (list.maxOfOrNull { it.id } ?: 0) + 1) }
    override suspend fun updateDocument(document: TripDocument) =
        documents.update { list -> list.map { if (it.id == document.id) document else it } }
    override suspend fun deleteDocument(document: TripDocument) =
        documents.update { list -> list.filter { it.id != document.id } }
    override suspend fun copyDocumentToInternalStorage(sourceUri: String): String? = copyResult
}

/** An implementation of [T] for dependencies a test never uses; any call to it fails the test. */
internal inline fun <reified T : Any> unused(): T =
    Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, method, _ ->
        error("Unexpected call to ${T::class.java.simpleName}.${method.name}")
    } as T
