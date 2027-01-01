package cat.company.wandervault.domain.usecase

import cat.company.wandervault.domain.repository.AppPreferencesRepository
import cat.company.wandervault.domain.repository.TripRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.time.DateTimeException
import java.time.ZoneId

/**
 * Use-case that resolves the timezone given to newly picked date-times in a trip.
 *
 * Uses the trip's own default timezone when set, then the app-wide default from Settings, and
 * finally the device timezone. Unknown timezone IDs are skipped.
 *
 * @param systemZone Supplies the device timezone; overridable for tests.
 */
class GetDefaultZoneIdUseCase(
    private val tripRepository: TripRepository,
    private val appPreferences: AppPreferencesRepository,
    private val systemZone: () -> ZoneId = { ZoneId.systemDefault() },
) {
    operator fun invoke(tripId: Int): Flow<ZoneId> = tripRepository.getTripById(tripId)
        .map { trip ->
            trip?.defaultTimezone.toZoneIdOrNull()
                ?: appPreferences.getDefaultTimezone().toZoneIdOrNull()
                ?: systemZone()
        }
        .distinctUntilChanged()

    private fun String?.toZoneIdOrNull(): ZoneId? = try {
        this?.let(ZoneId::of)
    } catch (_: DateTimeException) {
        null
    }
}
