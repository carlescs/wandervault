package cat.company.wandervault.domain.usecase

import cat.company.wandervault.domain.model.Destination
import cat.company.wandervault.domain.model.Trip
import cat.company.wandervault.domain.model.TripDocument
import cat.company.wandervault.domain.model.TripSearchResults
import cat.company.wandervault.domain.repository.DestinationRepository
import cat.company.wandervault.domain.repository.TripDocumentRepository
import cat.company.wandervault.domain.repository.TripRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import java.text.Normalizer

/**
 * Searches all trips, archived ones included, and their documents.
 *
 * Trips match on their title and the names of their stops; documents on their name and summary.
 * Every word of the query has to match. Upper case and accents are ignored.
 */
class SearchTripsUseCase(
    private val tripRepository: TripRepository,
    private val destinationRepository: DestinationRepository,
    private val documentRepository: TripDocumentRepository,
) {
    /** Emits the results for each query, and again when the trips change. Blank finds nothing. */
    operator fun invoke(queries: Flow<String>): Flow<TripSearchResults> =
        combine(queries, searchableTrips()) { query, trips ->
            val words = query.normalized().split(WHITESPACE).filter { it.isNotEmpty() }
            if (words.isEmpty()) return@combine TripSearchResults()
            TripSearchResults(
                trips = trips
                    .filter { item -> words.matchAll(listOf(item.trip.title) + item.destinations.map { it.name }) }
                    .map { it.trip },
                documents = trips.flatMap { item ->
                    item.documents
                        .filter { words.matchAll(listOfNotNull(it.name, it.summary)) }
                        .map { TripSearchResults.DocumentMatch(it, item.trip.title) }
                },
            )
        }

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun searchableTrips(): Flow<List<SearchableTrip>> =
        combine(tripRepository.getTrips(), tripRepository.getArchivedTrips()) { active, archived -> active + archived }
            .flatMapLatest { trips ->
                if (trips.isEmpty()) return@flatMapLatest flowOf(emptyList())
                combine(
                    trips.map { trip ->
                        combine(
                            destinationRepository.getDestinationsForTrip(trip.id),
                            documentRepository.getAllDocumentsForTrip(trip.id),
                        ) { destinations, documents -> SearchableTrip(trip, destinations, documents) }
                    },
                ) { it.toList() }
            }

    private data class SearchableTrip(
        val trip: Trip,
        val destinations: List<Destination>,
        val documents: List<TripDocument>,
    )

    private fun List<String>.matchAll(fields: List<String>): Boolean {
        val text = fields.joinToString("\n").normalized()
        return all { it in text }
    }

    private fun String.normalized(): String =
        Normalizer.normalize(this, Normalizer.Form.NFD).replace(ACCENTS, "").lowercase()

    private companion object {
        val WHITESPACE = Regex("\\s+")
        val ACCENTS = Regex("\\p{Mn}+")
    }
}
