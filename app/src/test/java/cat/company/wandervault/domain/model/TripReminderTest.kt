package cat.company.wandervault.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime

class TripReminderTest {

    private val madrid = ZoneId.of("Europe/Madrid")
    private val departure = ZonedDateTime.of(2026, 6, 15, 14, 0, 0, 0, madrid)

    private fun stop(id: Int, name: String, position: Int, vararg legs: TransportLeg) = Destination(
        id = id,
        tripId = 1,
        name = name,
        position = position,
        transport = Transport(id = id, destinationId = id, legs = legs.toList()),
    )

    private fun leg(type: TransportType, position: Int = 0, departs: ZonedDateTime? = null) =
        TransportLeg(transportId = 1, type = type, position = position, departureDateTime = departs)

    private fun hoursBefore(hours: Long): Instant = departure.minusHours(hours).toInstant()

    @Test
    fun `a flight gets a check-in reminder a day before and a departure reminder three hours before`() {
        val reminders = computeTripReminders(
            listOf(
                stop(1, "Madrid", 0, leg(TransportType.FLIGHT)).copy(departureDateTime = departure),
                Destination(id = 2, tripId = 1, name = "Rome", position = 1),
            ),
            hotels = emptyList(),
        )

        val checkIn = reminders.filterIsInstance<TripReminder.OnlineCheckIn>().single()
        val leaving = reminders.filterIsInstance<TripReminder.Departure>().single()
        assertEquals(2, reminders.size)
        assertEquals(hoursBefore(24), checkIn.triggerAt)
        assertEquals(hoursBefore(3), leaving.triggerAt)
        assertEquals("Rome", leaving.nextStop)
    }

    @Test
    fun `only the start of a journey gets a departure reminder`() {
        val flightTime = departure.plusHours(4)
        val reminders = computeTripReminders(
            listOf(
                stop(
                    1,
                    "Madrid",
                    0,
                    leg(TransportType.FLIGHT, position = 1, departs = flightTime),
                    leg(TransportType.TRAIN, position = 0, departs = departure),
                    leg(TransportType.FLIGHT, position = 2, departs = flightTime.plusHours(5)),
                ),
            ),
            hotels = emptyList(),
        )

        assertEquals(hoursBefore(1), reminders.filterIsInstance<TripReminder.Departure>().single().triggerAt)
        assertEquals(
            flightTime.minusHours(24).toInstant(),
            reminders.filterIsInstance<TripReminder.OnlineCheckIn>().single().triggerAt,
        )
    }

    @Test
    fun `a flight without a time doesn't borrow the time of an earlier leg`() {
        val reminders = computeTripReminders(
            listOf(
                stop(1, "Madrid", 0, leg(TransportType.TRAIN), leg(TransportType.FLIGHT, position = 1))
                    .copy(departureDateTime = departure),
            ),
            hotels = emptyList(),
        )

        assertTrue(reminders.single() is TripReminder.Departure)
    }

    @Test
    fun `hotels are reminded of on arrival when they have a name or address`() {
        val rome = Destination(id = 2, tripId = 1, name = "Rome", position = 1, arrivalDateTime = departure)
        val hotel = Hotel(destinationId = 2, name = "Hotel Roma")

        assertEquals(
            listOf(TripReminder.HotelCheckIn(1, 2, departure.toInstant(), hotel)),
            computeTripReminders(listOf(rome), listOf(hotel)),
        )
        assertTrue(computeTripReminders(listOf(rome), listOf(Hotel(destinationId = 2))).isEmpty())
        assertTrue(computeTripReminders(listOf(rome.copy(arrivalDateTime = null)), listOf(hotel)).isEmpty())
    }

    @Test
    fun `dates without a time send no departure alert and remind of the hotel in the morning`() {
        val midnight = departure.toLocalDate().atStartOfDay(madrid)
        val reminders = computeTripReminders(
            listOf(
                stop(1, "Madrid", 0, leg(TransportType.FLIGHT))
                    .copy(arrivalDateTime = midnight, departureDateTime = midnight.plusDays(2)),
            ),
            listOf(Hotel(destinationId = 1, name = "Hotel Madrid")),
        )

        assertEquals(midnight.withHour(9).toInstant(), reminders.single().triggerAt)
    }

    private val leaving = TripReminder.Departure(1, 1, hoursBefore(3), departure, "Madrid", "Rome", null)

    @Test
    fun `a reminder is shown once, when its time has come`() {
        val before = planReminders(listOf(leaving), hoursBefore(5), departure.minusHours(4))
        assertTrue(before.due.isEmpty())
        assertEquals(hoursBefore(3), before.nextCheck)

        val onTime = planReminders(listOf(leaving), hoursBefore(4), departure.minusHours(3))
        assertEquals(listOf(leaving), onTime.due)

        val after = planReminders(listOf(leaving), hoursBefore(3), departure.minusHours(2))
        assertTrue(after.due.isEmpty())
    }

    @Test
    fun `a reminder for something that is over is skipped`() {
        assertTrue(planReminders(listOf(leaving), hoursBefore(10), departure.plusMinutes(1)).due.isEmpty())
        assertEquals(listOf(leaving), planReminders(listOf(leaving), hoursBefore(10), departure.minusMinutes(1)).due)
    }

    @Test
    fun `the daily update is sent once at nine in the morning`() {
        val nine = departure.withHour(9)

        val early = planReminders(emptyList(), nine.minusHours(2).toInstant(), nine.minusHours(1))
        assertFalse(early.isDailyUpdateDue)
        assertEquals(nine.toInstant(), early.nextCheck)

        val onTime = planReminders(emptyList(), nine.minusHours(1).toInstant(), nine)
        assertTrue(onTime.isDailyUpdateDue)
        assertEquals(nine.plusDays(1).toInstant(), onTime.nextCheck)

        assertFalse(planReminders(emptyList(), nine.toInstant(), nine.plusHours(1)).isDailyUpdateDue)
    }

    @Test
    fun `nothing is caught up on when reminders are turned on`() {
        val now = departure.minusHours(2)
        val plan = planReminders(listOf(leaving), lastCheck = now.toInstant(), now = now)

        assertTrue(plan.due.isEmpty())
        assertFalse(plan.isDailyUpdateDue)
    }
}
