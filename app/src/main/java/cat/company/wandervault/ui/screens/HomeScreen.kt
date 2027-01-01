package cat.company.wandervault.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.AddPhotoAlternate
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Luggage
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cat.company.wandervault.R
import cat.company.wandervault.domain.model.Trip
import cat.company.wandervault.ui.sharedTripCoverBounds
import cat.company.wandervault.ui.theme.WanderVaultTheme
import coil.compose.AsyncImage
import coil.request.ImageRequest
import org.koin.androidx.compose.koinViewModel
import java.time.LocalDate

/**
 * Home screen – displays the user's list of trips.
 *
 * When no trips exist an empty-state message is shown.
 * A FAB opens the [AddTripDialog] to create a new trip.
 */
@Composable
fun HomeScreen(modifier: Modifier = Modifier, viewModel: HomeViewModel = koinViewModel(), onTripClick: (Int) -> Unit = {}) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    val archivedMessage = stringResource(R.string.trip_archived_snackbar)
    val undoLabel = stringResource(R.string.undo)
    LaunchedEffect(Unit) {
        viewModel.archiveUndoEvents.collect { trip ->
            val result = snackbarHostState.showSnackbar(
                message = archivedMessage,
                actionLabel = undoLabel,
                duration = SnackbarDuration.Short,
            )
            if (result == SnackbarResult.ActionPerformed) {
                viewModel.onUndoArchive(trip)
            }
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        HomeScreenContent(
            uiState = uiState,
            onAddTripClick = viewModel::onAddTripClick,
            onDismissDialog = viewModel::onDismissAddTripDialog,
            onTitleChange = viewModel::onAddTripTitleChange,
            onImageUriChange = viewModel::onAddTripImageUriChange,
            onTimezoneChange = viewModel::onAddTripTimezoneChange,
            onSaveTrip = viewModel::onSaveTrip,
            onEditTripClick = viewModel::onEditTripClick,
            onDismissEditDialog = viewModel::onDismissEditTripDialog,
            onEditTitleChange = viewModel::onEditTripTitleChange,
            onEditImageUriChange = viewModel::onEditTripImageUriChange,
            onEditTimezoneChange = viewModel::onEditTripTimezoneChange,
            onUpdateTrip = viewModel::onUpdateTrip,
            onDeleteTripClick = viewModel::onDeleteTripClick,
            onConfirmDeleteTrip = viewModel::onConfirmDeleteTrip,
            onDismissDeleteDialog = viewModel::onDismissDeleteTripDialog,
            onFavoriteClick = viewModel::onToggleFavorite,
            onArchiveClick = viewModel::onArchiveTrip,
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
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HomeScreenContent(
    uiState: HomeUiState,
    onAddTripClick: () -> Unit,
    onDismissDialog: () -> Unit,
    onTitleChange: (String) -> Unit,
    onImageUriChange: (String?) -> Unit,
    onTimezoneChange: (String?) -> Unit = {},
    onSaveTrip: () -> Unit,
    onEditTripClick: (Trip) -> Unit,
    onDismissEditDialog: () -> Unit,
    onEditTitleChange: (String) -> Unit,
    onEditImageUriChange: (String?) -> Unit,
    onEditTimezoneChange: (String?) -> Unit = {},
    onUpdateTrip: () -> Unit,
    onDeleteTripClick: (Trip) -> Unit = {},
    onConfirmDeleteTrip: () -> Unit = {},
    onDismissDeleteDialog: () -> Unit = {},
    onFavoriteClick: (Trip) -> Unit = {},
    onArchiveClick: (Trip) -> Unit = {},
    onTripClick: (Int) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()
    val isFabExpanded by remember { derivedStateOf { listState.firstVisibleItemIndex == 0 } }

    Box(modifier = modifier.fillMaxSize()) {
        if (uiState.trips.isEmpty()) {
            EmptyState(
                icon = Icons.Outlined.Luggage,
                title = stringResource(R.string.trips_empty_title),
                message = stringResource(R.string.trips_empty_subtitle),
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item(key = "header") {
                    ScreenHeader(
                        title = stringResource(R.string.home_title),
                        subtitle = pluralStringResource(R.plurals.home_trip_count, uiState.trips.size, uiState.trips.size),
                    )
                }
                items(uiState.trips, key = { it.id }) { trip ->
                    val currentArchiveAction by rememberUpdatedState(newValue = { onArchiveClick(trip) })
                    SwipeToRevealBox(
                        icon = Icons.Default.Archive,
                        iconContentDescription = stringResource(R.string.archive_trip_content_desc),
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

    if (uiState.showEditTripDialog) {
        EditTripDialog(
            title = uiState.editTripTitle,
            onTitleChange = onEditTitleChange,
            imageUri = uiState.editTripImageUri,
            onImageUriChange = onEditImageUriChange,
            timezone = uiState.editTripTimezone,
            onTimezoneChange = onEditTimezoneChange,
            isFormValid = uiState.isEditTripFormValid,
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

/**
 * Home list card: a [TripCoverCard] with a favourite toggle and an overflow menu for the less
 * frequent edit / archive / delete actions.
 */
@Composable
private fun TripCard(trip: Trip, onEditClick: () -> Unit, onDeleteClick: () -> Unit = {}, onFavoriteClick: () -> Unit = {}, onArchiveClick: () -> Unit = {}, onCardClick: () -> Unit = {}, modifier: Modifier = Modifier) {
    var menuExpanded by remember { mutableStateOf(false) }
    TripCoverCard(
        trip = trip,
        onClick = onCardClick,
        modifier = modifier,
        coverModifier = Modifier.sharedTripCoverBounds(trip.id),
    ) {
        IconToggleButton(
            checked = trip.isFavorite,
            onCheckedChange = { onFavoriteClick() },
        ) {
            Icon(
                imageVector = if (trip.isFavorite) Icons.Default.Favorite else Icons.Outlined.FavoriteBorder,
                contentDescription = stringResource(if (trip.isFavorite) R.string.trip_remove_favorite else R.string.trip_add_favorite),
            )
        }
        Box {
            IconButton(onClick = { menuExpanded = true }) {
                Icon(
                    imageVector = Icons.Default.MoreVert,
                    contentDescription = stringResource(R.string.trip_more_options),
                )
            }
            DropdownMenu(
                expanded = menuExpanded,
                onDismissRequest = { menuExpanded = false },
            ) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.edit_trip_content_desc)) },
                    leadingIcon = { Icon(Icons.Outlined.Edit, contentDescription = null) },
                    onClick = {
                        menuExpanded = false
                        onEditClick()
                    },
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.archive_trip_content_desc)) },
                    leadingIcon = { Icon(Icons.Outlined.Archive, contentDescription = null) },
                    onClick = {
                        menuExpanded = false
                        onArchiveClick()
                    },
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.delete_trip_content_desc), color = MaterialTheme.colorScheme.error) },
                    leadingIcon = { Icon(Icons.Outlined.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                    onClick = {
                        menuExpanded = false
                        onDeleteClick()
                    },
                )
            }
        }
    }
}

/**
 * Shared dialog for creating or editing a trip.
 *
 * @param dialogTitle The title shown at the top of the dialog.
 * @param title The current trip name input value.
 * @param onTitleChange Called when the user changes the trip name.
 * @param imageUri The currently selected background image URI, or null if none chosen.
 * @param onImageUriChange Called when the user picks or removes a background image.
 * @param timezone The IANA timezone ID for this trip, or null for device default.
 * @param onTimezoneChange Called when the user selects a timezone.
 * @param isFormValid Whether the form inputs are valid, enabling the save button.
 * @param onSave Called when the user confirms the dialog.
 * @param onDismiss Called when the user cancels or dismisses the dialog.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TripFormDialog(
    dialogTitle: String,
    dialogIcon: ImageVector,
    title: String,
    onTitleChange: (String) -> Unit,
    imageUri: String?,
    onImageUriChange: (String?) -> Unit,
    timezone: String?,
    onTimezoneChange: (String?) -> Unit,
    isFormValid: Boolean,
    onSave: () -> Unit,
    onDismiss: () -> Unit,
) {
    val imagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri: Uri? ->
        // A null result means the picker was cancelled; keep the current image in that case.
        if (uri != null) onImageUriChange(uri.toString())
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { DialogIcon(dialogIcon) },
        title = { Text(dialogTitle) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                OutlinedTextField(
                    value = title,
                    onValueChange = onTitleChange,
                    label = { Text(stringResource(R.string.add_trip_name_label)) },
                    leadingIcon = { Icon(Icons.Outlined.Luggage, contentDescription = null) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    modifier = Modifier.fillMaxWidth(),
                )
                TimezoneDropdown(
                    selectedTimezone = timezone,
                    onTimezoneChange = onTimezoneChange,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (imageUri != null) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(120.dp)
                            .clip(MaterialTheme.shapes.medium),
                    ) {
                        AsyncImage(
                            model = ImageRequest.Builder(LocalContext.current)
                                .data(Uri.parse(imageUri))
                                .crossfade(true)
                                .build(),
                            contentDescription = stringResource(R.string.trip_image_content_desc),
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                        FilledTonalIconButton(
                            onClick = { onImageUriChange(null) },
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(4.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = stringResource(R.string.trip_image_remove),
                            )
                        }
                    }
                } else {
                    OutlinedButton(
                        onClick = {
                            imagePicker.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                            )
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.AddPhotoAlternate,
                            contentDescription = null,
                            modifier = Modifier.size(ButtonDefaults.IconSize),
                        )
                        Spacer(modifier = Modifier.width(ButtonDefaults.IconSpacing))
                        Text(stringResource(R.string.trip_image_pick))
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onSave, enabled = isFormValid) { Text(stringResource(R.string.add_trip_save)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.dialog_cancel)) }
        },
    )
}

@Composable
private fun AddTripDialog(
    title: String,
    onTitleChange: (String) -> Unit,
    imageUri: String?,
    onImageUriChange: (String?) -> Unit,
    timezone: String?,
    onTimezoneChange: (String?) -> Unit,
    isFormValid: Boolean,
    onSave: () -> Unit,
    onDismiss: () -> Unit,
) {
    TripFormDialog(
        dialogTitle = stringResource(R.string.add_trip_title),
        dialogIcon = Icons.Outlined.Luggage,
        title = title,
        onTitleChange = onTitleChange,
        imageUri = imageUri,
        onImageUriChange = onImageUriChange,
        timezone = timezone,
        onTimezoneChange = onTimezoneChange,
        isFormValid = isFormValid,
        onSave = onSave,
        onDismiss = onDismiss,
    )
}

@Composable
private fun EditTripDialog(
    title: String,
    onTitleChange: (String) -> Unit,
    imageUri: String?,
    onImageUriChange: (String?) -> Unit,
    timezone: String?,
    onTimezoneChange: (String?) -> Unit,
    isFormValid: Boolean,
    onSave: () -> Unit,
    onDismiss: () -> Unit,
) {
    TripFormDialog(
        dialogTitle = stringResource(R.string.edit_trip_title),
        dialogIcon = Icons.Outlined.Edit,
        title = title,
        onTitleChange = onTitleChange,
        imageUri = imageUri,
        onImageUriChange = onImageUriChange,
        timezone = timezone,
        onTimezoneChange = onTimezoneChange,
        isFormValid = isFormValid,
        onSave = onSave,
        onDismiss = onDismiss,
    )
}

/** Confirmation dialog shown before permanently deleting a trip. */
@Composable
private fun DeleteTripConfirmationDialog(
    tripTitle: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    DestructiveConfirmationDialog(
        title = stringResource(R.string.home_delete_trip_dialog_title),
        message = stringResource(R.string.home_delete_trip_dialog_message, tripTitle),
        confirmLabel = stringResource(R.string.home_delete_trip_dialog_confirm),
        onConfirm = onConfirm,
        onDismiss = onDismiss,
    )
}

/**
 * An outlined text field that opens a timezone picker dialog when tapped.
 *
 * "App default" (the timezone chosen in Settings, or the device's) is shown when
 * [selectedTimezone] is `null`.  Selecting a timezone calls [onTimezoneChange] with the IANA zone ID string.
 */
@Composable
private fun TimezoneDropdown(
    selectedTimezone: String?,
    onTimezoneChange: (String?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val appDefaultLabel = stringResource(R.string.trip_timezone_app_default)
    var showPicker by rememberSaveable { mutableStateOf(false) }
    val displayValue = selectedTimezone ?: appDefaultLabel

    if (showPicker) {
        TimezonePickerDialog(
            selectedZoneId = selectedTimezone,
            isDeviceDefaultSelected = selectedTimezone == null,
            appDefaultLabel = appDefaultLabel,
            onTimezoneSelected = { zoneId ->
                onTimezoneChange(zoneId)
                showPicker = false
            },
            onDismiss = { showPicker = false },
        )
    }

    Box(modifier = modifier) {
        OutlinedTextField(
            value = displayValue,
            onValueChange = {},
            readOnly = true,
            label = { Text(stringResource(R.string.trip_timezone_label)) },
            leadingIcon = { Icon(Icons.Outlined.Public, contentDescription = null) },
            trailingIcon = {
                Icon(Icons.Default.ArrowDropDown, contentDescription = null)
            },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
        )
        Box(
            modifier = Modifier
                .matchParentSize()
                .semantics {
                    role = Role.Button
                    contentDescription = displayValue
                }
                .clickable { showPicker = true },
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun HomeScreenEmptyPreview() {
    WanderVaultTheme {
        HomeScreenContent(
            uiState = HomeUiState(),
            onAddTripClick = {},
            onDismissDialog = {},
            onTitleChange = {},
            onImageUriChange = {},
            onSaveTrip = {},
            onEditTripClick = {},
            onDismissEditDialog = {},
            onEditTitleChange = {},
            onEditImageUriChange = {},
            onUpdateTrip = {},
        )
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
        HomeScreenContent(
            uiState = HomeUiState(trips = sampleTrips),
            onAddTripClick = {},
            onDismissDialog = {},
            onTitleChange = {},
            onImageUriChange = {},
            onSaveTrip = {},
            onEditTripClick = {},
            onDismissEditDialog = {},
            onEditTitleChange = {},
            onEditImageUriChange = {},
            onUpdateTrip = {},
        )
    }
}
