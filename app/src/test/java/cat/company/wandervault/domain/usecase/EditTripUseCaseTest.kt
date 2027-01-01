package cat.company.wandervault.domain.usecase

import cat.company.wandervault.FakeImageRepository
import cat.company.wandervault.InMemoryTripRepository
import cat.company.wandervault.domain.model.Trip
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EditTripUseCaseTest {

    private val trips = InMemoryTripRepository(
        Trip(1, "Paris", imageUri = "file:///old", aiDescription = "Summary", isFavorite = true),
    )

    @Test
    fun `only the edited fields change`() = runTest {
        val images = FakeImageRepository()
        EditTripUseCase(trips, images)(1, "Rome", "file:///old", "Europe/Rome")

        assertEquals(
            Trip(1, "Rome", "file:///old", aiDescription = "Summary", isFavorite = true, defaultTimezone = "Europe/Rome"),
            trips.trip(1),
        )
        assertTrue(images.deleted.isEmpty())
    }

    @Test
    fun `a new cover is copied and the old one deleted`() = runTest {
        val images = FakeImageRepository()
        EditTripUseCase(trips, images)(1, "Paris", "content://new", null)

        assertEquals("file:///copied", trips.trip(1)?.imageUri)
        assertEquals(listOf("file:///old"), images.deleted)
    }

    @Test
    fun `the cover is kept when copying the new one fails`() = runTest {
        val images = FakeImageRepository(copyResult = null)
        EditTripUseCase(trips, images)(1, "Paris", "content://new", null)

        assertEquals("file:///old", trips.trip(1)?.imageUri)
        assertTrue(images.deleted.isEmpty())
    }

    @Test
    fun `removing the cover deletes its file`() = runTest {
        val images = FakeImageRepository()
        EditTripUseCase(trips, images)(1, "Paris", null, null)

        assertNull(trips.trip(1)?.imageUri)
        assertEquals(listOf("file:///old"), images.deleted)
    }
}
