package cat.company.wandervault.domain.model

/** The trips and documents that match a search. */
data class TripSearchResults(
    val trips: List<Trip> = emptyList(),
    val documents: List<DocumentMatch> = emptyList(),
) {
    /** A matching [document] with the title of the trip it belongs to. */
    data class DocumentMatch(val document: TripDocument, val tripTitle: String)

    val isEmpty: Boolean
        get() = trips.isEmpty() && documents.isEmpty()
}
