package cat.company.wandervault.domain.usecase

import cat.company.wandervault.domain.model.Trip
import cat.company.wandervault.domain.repository.TripRepository

/** Use-case that stores a new trip and returns its generated ID. */
class SaveTripUseCase(private val repository: TripRepository) {
    suspend operator fun invoke(trip: Trip): Int = repository.saveTrip(trip)
}
