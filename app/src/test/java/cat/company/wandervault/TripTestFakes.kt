package cat.company.wandervault

import cat.company.wandervault.domain.model.Trip
import cat.company.wandervault.domain.repository.ImageRepository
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

/** An implementation of [T] for dependencies a test never uses; any call to it fails the test. */
internal inline fun <reified T : Any> unused(): T =
    Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, method, _ ->
        error("Unexpected call to ${T::class.java.simpleName}.${method.name}")
    } as T
