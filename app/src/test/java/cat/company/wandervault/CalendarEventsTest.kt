package cat.company.wandervault

import cat.company.wandervault.domain.model.Activity
import cat.company.wandervault.domain.model.Destination
import cat.company.wandervault.ui.screens.CalendarEvent
import cat.company.wandervault.ui.screens.HotelEditState
import cat.company.wandervault.ui.screens.calendarEvents
import cat.company.wandervault.ui.screens.mapsQuery
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class CalendarEventsTest {

    private val start = ZonedDateTime.of(2026, 6, 1, 10, 0, 0, 0, ZoneId.of("Europe/Madrid"))

    @Test
    fun `travel and dated activities are listed in order`() {
        val events = calendarEvents(
            destinations = listOf(
                Destination(1, 1, "Madrid", 0, departureDateTime = start),
                Destination(2, 1, "Rome", 1, arrivalDateTime = start.plusHours(3)),
            ),
            activities = listOf(
                Activity(1, 2, "Colosseum", dateTime = start.plusDays(1)),
                Activity(2, 2, "Someday"),
            ),
        )

        assertEquals(
            listOf(
                CalendarEvent(CalendarEvent.Kind.DEPARTURE, "Madrid", start, 1),
                CalendarEvent(CalendarEvent.Kind.ARRIVAL, "Rome", start.plusHours(3), 2),
                CalendarEvent(CalendarEvent.Kind.ACTIVITY, "Colosseum", start.plusDays(1), 2),
            ),
            events,
        )
    }

    @Test
    fun `maps look up the address, or the hotel in its city`() {
        assertEquals("Via Roma 1", HotelEditState(name = "Hotel Roma", address = " Via Roma 1 ").mapsQuery("Rome"))
        assertEquals("Hotel Roma, Rome", HotelEditState(name = "Hotel Roma").mapsQuery("Rome"))
        assertNull(HotelEditState().mapsQuery("Rome"))
    }
}
