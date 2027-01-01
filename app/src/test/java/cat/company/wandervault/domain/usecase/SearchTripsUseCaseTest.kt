package cat.company.wandervault.domain.usecase

import cat.company.wandervault.InMemoryTripRepository
import cat.company.wandervault.domain.model.Destination
import cat.company.wandervault.domain.model.Trip
import cat.company.wandervault.domain.model.TripDocument
import cat.company.wandervault.domain.model.TripSearchResults
import cat.company.wandervault.domain.repository.DestinationRepository
import cat.company.wandervault.domain.repository.TripDocumentRepository
import cat.company.wandervault.unused
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchTripsUseCaseTest {

    private val spain = Trip(1, "Andalucía")
    private val old = Trip(2, "Summer 2019", isArchived = true)
    private val ticket = TripDocument(1, 1, name = "Train ticket.pdf", uri = "", mimeType = "", summary = "Seat 12 to Córdoba")
    private val photo = TripDocument(2, 2, name = "Passport.png", uri = "", mimeType = "")

    private val destinations = object : DestinationRepository by unused() {
        override fun getDestinationsForTrip(tripId: Int): Flow<List<Destination>> =
            flowOf(listOf(Destination(tripId, tripId, if (tripId == 1) "Córdoba" else "Lisbon", 0)))
    }
    private val documents = object : TripDocumentRepository by unused() {
        override fun getAllDocumentsForTrip(tripId: Int): Flow<List<TripDocument>> =
            flowOf(listOf(ticket, photo).filter { it.tripId == tripId })
    }

    private suspend fun search(query: String, vararg trips: Trip = arrayOf(spain, old)): TripSearchResults =
        SearchTripsUseCase(InMemoryTripRepository(*trips), destinations, documents)(flowOf(query)).first()

    @Test
    fun `accents and upper case don't matter`() = runTest {
        assertEquals(listOf(spain), search("ANDALUCIA").trips)
    }

    @Test
    fun `stops and document summaries match too`() = runTest {
        val results = search("cordoba")

        assertEquals(listOf(spain), results.trips)
        assertEquals(listOf(TripSearchResults.DocumentMatch(ticket, "Andalucía")), results.documents)
    }

    @Test
    fun `archived trips and their documents are included`() = runTest {
        assertEquals(listOf(old), search("lisbon").trips)
        assertEquals(listOf(photo), search("passport").documents.map { it.document })
    }

    @Test
    fun `every word has to match, in any order`() = runTest {
        assertEquals(1, search("ticket train").documents.size)
        assertTrue(search("train boat").isEmpty)
    }

    @Test
    fun `a blank query or an empty app finds nothing`() = runTest {
        assertTrue(search("  ").isEmpty)
        assertTrue(search("rome", trips = arrayOf()).isEmpty)
    }
}
