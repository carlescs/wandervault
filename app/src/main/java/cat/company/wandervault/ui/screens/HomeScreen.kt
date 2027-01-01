package cat.company.wandervault.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Unarchive
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.Luggage
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cat.company.wandervault.R
import cat.company.wandervault.domain.model.Trip
import cat.company.wandervault.ui.sharedTripCoverBounds
import cat.company.wandervault.ui.theme.WanderVaultTheme
import java.time.LocalDate
import org.koin.androidx.compose.koinViewModel

/**
 * Home screen – the app's start screen, listing the user's trips.
 *
 * Filter chips switch between all active trips, favorites and archived trips. A FAB opens the
 * [AddTripDialog], and a new trip is opened as soon as it has been created.
 */
@Composable
fun HomeScreen(
    modifier: Modifier = Modifier,
    viewModel: HomeViewModel = koinViewModel(),
    onTripClick: (Int) -> Unit = {},
    onSearchClick: () -> Unit = {},
    onSettingsClick: () -> Unit = {},
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    val archivedMessage = stringResource(R.string.trip_archived_snackbar)
    val unarchivedMessage = stringResource(R.string.trip_unarchived_snackbar)
    val undoLabel = stringResource(R.string.undo)
    LaunchedEffect(Unit) {
        viewModel.archiveUndoEvents.collect { change ->
            val result = snackbarHostState.showSnackbar(
                message = if (change.isArchived) archivedMessage else unarchivedMessage,
                actionLabel = undoLabel,
                duration = SnackbarDuration.Short,
            )
            if (result == SnackbarResult.ActionPerformed) {
                viewModel.onUndoArchiveChange(change)
            }
        }
    }

    val currentOnTripClick by rememberUpdatedState(onTripClick)
    LaunchedEffect(Unit) {
        viewModel.tripCreatedEvents.collect { tripId -> currentOnTripClick(tripId) }
    }

    // Back first returns to the full list, as it did when the filters were separate screens.
    BackHandler(enabled = uiState.filter != TripFilter.ALL) {
        viewModel.onFilterChange(TripFilter.ALL)
    }

    Box(modifier = modifier.fillMaxSize()) {
        HomeScreenContent(
            uiState = uiState,
            onFilterChange = viewModel::onFilterChange,
            onSearchClick = onSearchClick,
            onSettingsClick = onSettingsClick,
            onAddTripClick = viewModel::onAddTripClick,
            onDismissDialog = viewModel::onDismissAddTripDialog,
            onTitleChange = viewModel::onAddTripTitleChange,
            onImageUriChange = viewModel::onAddTripImageUriChange,
            onTimezoneChange = viewModel::onAddTripTimezoneChange,
            onSaveTrip = viewModel::onSaveTrip,
            onEditTripClick = viewModel::onEditTripClick,
            onEditFormChange = viewModel::onEditFormChange,
            onDismissEditDialog = viewModel::onDismissEditTripDialog,
            onUpdateTrip = viewModel::onUpdateTrip,
            onDeleteTripClick = viewModel::onDeleteTripClick,
            onConfirmDeleteTrip = viewModel::onConfirmDeleteTrip,
            onDismissDeleteDialog = viewModel::onDismissDeleteTripDialog,
            onFavoriteClick = viewModel::onToggleFavorite,
            onArchiveClick = viewModel::onToggleArchived,
            onTripClick = onTripClick,
            modifier = Modifier.fillMaxSize(),
        )
        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier.align(Alignment.BottomCenter),
        )
    }
}

/**
 * Stateless presentation of the home screen.
 *
 * Accepts a [HomeUiState] snapshot and event callbacks so it can be reused
 * in `@Preview` functions without a real [HomeViewModel].
 */
@Composable
internal fun HomeScreenContent(
    uiState: HomeUiState,
    modifier: Modifier = Modifier,
    onFilterChange: (TripFilter) -> Unit = {},
    onSearchClick: () -> Unit = {},
    onSettingsClick: () -> Unit = {},
    onAddTripClick: () -> Unit = {},
    onDismissDialog: () -> Unit = {},
    onTitleChange: (String) -> Unit = {},
    onImageUriChange: (String?) -> Unit = {},
    onTimezoneChange: (String?) -> Unit = {},
    onSaveTrip: () -> Unit = {},
    onEditTripClick: (Trip) -> Unit = {},
    onEditFormChange: (TripEditForm) -> Unit = {},
    onDismissEditDialog: () -> Unit = {},
    onUpdateTrip: () -> Unit = {},
    onDeleteTripClick: (Trip) -> Unit = {},
    onConfirmDeleteTrip: () -> Unit = {},
    onDismissDeleteDialog: () -> Unit = {},
    onFavoriteClick: (Trip) -> Unit = {},
    onArchiveClick: (Trip) -> Unit = {},
    onTripClick: (Int) -> Unit = {},
) {
    val listState = rememberLazyListState()
    val isFabExpanded by remember { derivedStateOf { listState.firstVisibleItemIndex == 0 } }

    Box(modifier = modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "header") {
                HomeHeader(
                    tripCount = uiState.trips.size.takeIf { it > 0 },
                    onSearchClick = onSearchClick,
                    onSettingsClick = onSettingsClick,
                )
            }
            item(key = "filters") {
                TripFilterChips(selected = uiState.filter, onSelected = onFilterChange)
            }
            if (uiState.isLoading) {
                item(key = "loading") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(32.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator()
                    }
                }
            } else if (uiState.trips.isEmpty()) {
                item(key = "empty") { HomeEmptyState(filter = uiState.filter) }
            }
            items(uiState.trips, key = { it.id }) { trip ->
                val currentArchiveAction by rememberUpdatedState(newValue = { onArchiveClick(trip) })
                SwipeToRevealBox(
                    icon = if (trip.isArchived) Icons.Default.Unarchive else Icons.Default.Archive,
                    iconContentDescription = stringResource(
                        if (trip.isArchived) R.string.unarchive_trip_content_desc else R.string.archive_trip_content_desc,
                    ),
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    iconTint = MaterialTheme.colorScheme.onSecondaryContainer,
                    onAction = { currentArchiveAction() },
                    modifier = Modifier.animateItem(),
                ) {
                    TripCard(
                        trip = trip,
                        onEditClick = { onEditTripClick(trip) },
                        onDeleteClick = { onDeleteTripClick(trip) },
                        onFavoriteClick = { onFavoriteClick(trip) },
                        onArchiveClick = { onArchiveClick(trip) },
                        onCardClick = { onTripClick(trip.id) },
                    )
                }
            }
        }

        ExtendedFloatingActionButton(
            text = { Text(stringResource(R.string.add_trip_title)) },
            icon = { Icon(Icons.Default.Add, contentDescription = stringResource(R.string.add_trip_content_desc)) },
            expanded = isFabExpanded,
            onClick = onAddTripClick,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(16.dp),
        )
    }

    if (uiState.showAddTripDialog) {
        AddTripDialog(
            title = uiState.addTripTitle,
            onTitleChange = onTitleChange,
            imageUri = uiState.addTripImageUri,
            onImageUriChange = onImageUriChange,
            timezone = uiState.addTripTimezone,
            onTimezoneChange = onTimezoneChange,
            isFormValid = uiState.isAddTripFormValid,
            onSave = onSaveTrip,
            onDismiss = onDismissDialog,
        )
    }

    uiState.editForm?.let { form ->
        EditTripDialog(
            form = form,
            onFormChange = onEditFormChange,
            onSave = onUpdateTrip,
            onDismiss = onDismissEditDialog,
        )
    }

    uiState.tripToDelete?.let { trip ->
        DeleteTripConfirmationDialog(
            tripTitle = trip.title,
            onConfirm = onConfirmDeleteTrip,
            onDismiss = onDismissDeleteDialog,
        )
    }
}

/** Screen title with the number of trips shown and buttons that open search and Settings. */
@Composable
private fun HomeHeader(tripCount: Int?, onSearchClick: () -> Unit, onSettingsClick: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        ScreenHeader(
            title = stringResource(R.string.home_title),
            subtitle = tripCount?.let { pluralStringResource(R.plurals.home_trip_count, it, it) },
            modifier = Modifier.weight(1f),
        )
        IconButton(onClick = onSearchClick) {
            Icon(
                imageVector = Icons.Outlined.Search,
                contentDescription = stringResource(R.string.search_hint),
            )
        }
        IconButton(onClick = onSettingsClick) {
            Icon(
                imageVector = Icons.Outlined.Settings,
                contentDescription = stringResource(R.string.settings_title),
            )
        }
    }
}

/** Single-choice chips that select which trips are listed. */
@Composable
private fun TripFilterChips(selected: TripFilter, onSelected: (TripFilter) -> Unit) {
    Row(
        modifier = Modifier
            .horizontalScroll(rememberScrollState())
            .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        TripFilter.entries.forEach { filter ->
            FilterChip(
                selected = filter == selected,
                onClick = { onSelected(filter) },
                label = { Text(stringResource(filter.labelRes)) },
                leadingIcon = if (filter == selected) {
                    {
                        Icon(
                            imageVector = Icons.Default.Check,
                            contentDescription = null,
                            modifier = Modifier.size(FilterChipDefaults.IconSize),
                        )
                    }
                } else {
                    null
                },
            )
        }
    }
}

private val TripFilter.labelRes: Int
    get() = when (this) {
        TripFilter.ALL -> R.string.home_filter_all
        TripFilter.FAVORITES -> R.string.home_filter_favorites
        TripFilter.ARCHIVED -> R.string.home_filter_archived
    }

@Composable
private fun LazyItemScope.HomeEmptyState(filter: TripFilter) {
    val (icon, title, message) = when (filter) {
        TripFilter.ALL -> Triple(Icons.Outlined.Luggage, R.string.trips_empty_title, R.string.trips_empty_subtitle)
        TripFilter.FAVORITES -> Triple(Icons.Outlined.FavoriteBorder, R.string.favorites_empty_title, R.string.favorites_empty)
        TripFilter.ARCHIVED -> Triple(Icons.Outlined.Inventory2, R.string.archive_empty_title, R.string.archive_empty)
    }
    EmptyState(
        icon = icon,
        title = stringResource(title),
        message = stringResource(message),
        modifier = Modifier.fillParentMaxHeight(0.65f),
    )
}

/**
 * Home list card: a [TripCoverCard] with a favourite toggle and an overflow menu for the less
 * frequent edit / archive / delete actions. Archived trips are shown in greyscale and can't be
 * marked as favourites, because the favourites filter leaves them out.
 */
@Composable
private fun TripCard(
    trip: Trip,
    onEditClick: () -> Unit,
    onDeleteClick: () -> Unit,
    onFavoriteClick: () -> Unit,
    onArchiveClick: () -> Unit,
    onCardClick: () -> Unit,
) {
    TripCoverCard(
        trip = trip,
        onClick = onCardClick,
        coverModifier = Modifier.sharedTripCoverBounds(trip.id),
        desaturated = trip.isArchived,
    ) {
        if (!trip.isArchived) {
            TripFavoriteButton(isFavorite = trip.isFavorite, onClick = onFavoriteClick)
        }
        TripActionsMenu(
            isArchived = trip.isArchived,
            onEditClick = onEditClick,
            onArchiveClick = onArchiveClick,
            onDeleteClick = onDeleteClick,
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun HomeScreenEmptyPreview() {
    WanderVaultTheme {
        HomeScreenContent(uiState = HomeUiState(isLoading = false))
    }
}

@Preview(showBackground = true)
@Composable
private fun HomeScreenWithTripsPreview() {
    val sampleTrips = listOf(
        Trip(1, "Paris Getaway", startDate = LocalDate.of(2024, 6, 1), endDate = LocalDate.of(2024, 6, 10)),
        Trip(2, "Tokyo Adventure", isFavorite = true),
    )
    WanderVaultTheme {
        HomeScreenContent(uiState = HomeUiState(trips = sampleTrips, isLoading = false))
    }
}

@Preview(showBackground = true)
@Composable
private fun HomeScreenArchivedPreview() {
    WanderVaultTheme {
        HomeScreenContent(
            uiState = HomeUiState(
                trips = listOf(Trip(1, "Paris Getaway", isArchived = true)),
                filter = TripFilter.ARCHIVED,
                isLoading = false,
            ),
        )
    }
}
