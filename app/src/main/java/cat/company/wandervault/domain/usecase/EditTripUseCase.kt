package cat.company.wandervault.domain.usecase

import cat.company.wandervault.domain.repository.ImageRepository
import cat.company.wandervault.domain.repository.TripRepository
import kotlinx.coroutines.flow.first

/**
 * Use-case that applies the user's changes from the edit dialog to a stored trip.
 *
 * The trip is re-read before saving, so fields that changed while the dialog was open (such as an
 * AI summary that finished generating) are kept. A newly picked cover is copied to internal
 * storage and the one it replaces is deleted; if copying fails, the current cover is kept.
 */
class EditTripUseCase(
    private val tripRepository: TripRepository,
    private val imageRepository: ImageRepository,
) {
    /**
     * @param imageUri The cover to use: the current one, a newly picked `content://` URI, or `null`
     *   to remove the cover.
     * @param timezone IANA timezone ID, or `null` to use the app default.
     */
    suspend operator fun invoke(tripId: Int, title: String, imageUri: String?, timezone: String?) {
        val trip = tripRepository.getTripById(tripId).first() ?: return
        val oldImageUri = trip.imageUri
        val newImageUri = if (imageUri != null && imageUri.startsWith("content://")) {
            imageRepository.copyToInternalStorage(imageUri) ?: oldImageUri
        } else {
            imageUri
        }
        tripRepository.updateTrip(
            trip.copy(title = title, imageUri = newImageUri, defaultTimezone = timezone),
        )
        if (oldImageUri != null && oldImageUri.startsWith("file://") && oldImageUri != newImageUri) {
            imageRepository.deleteFromInternalStorage(oldImageUri)
        }
    }
}
