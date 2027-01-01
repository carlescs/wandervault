package cat.company.wandervault.domain.model

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class TripOrderTest {

    private val today = LocalDate.of(2026, 6, 15)

    private fun trip(id: Int, start: Long? = null, end: Long? = start) =
        Trip(id, "Trip $id", startDate = start?.let(today::plusDays), endDate = end?.let(today::plusDays))

    @Test
    fun `current and upcoming trips come first, then undated, then the most recent past ones`() {
        val longAgo = trip(1, -400, -390)
        val lastMonth = trip(2, -30, -20)
        val undated = trip(3)
        val nextYear = trip(4, 300, 310)
        val endsToday = trip(5, -5, 0)
        val tomorrow = trip(6, 1, 4)

        val sorted = listOf(longAgo, lastMonth, undated, nextYear, endsToday, tomorrow)
            .sortedWith(tripListOrder(today))

        assertEquals(listOf(endsToday, tomorrow, nextYear, undated, lastMonth, longAgo), sorted)
    }
}
