package cat.company.wandervault.ui.screens

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import cat.company.wandervault.domain.model.TripSearchResults
import cat.company.wandervault.domain.usecase.SearchTripsUseCase
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn

/** ViewModel for the search screen. */
class SearchViewModel(searchTrips: SearchTripsUseCase) : ViewModel() {

    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()

    /** What matches [query], or `null` until the trips have been loaded. */
    val results: StateFlow<TripSearchResults?> = searchTrips(_query)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), null)

    fun onQueryChange(query: String) {
        _query.value = query
    }

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
    }
}
