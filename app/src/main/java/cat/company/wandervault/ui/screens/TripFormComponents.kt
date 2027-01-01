package cat.company.wandervault.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.AddPhotoAlternate
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Luggage
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import cat.company.wandervault.R
import cat.company.wandervault.domain.model.Trip
import coil.compose.AsyncImage
import coil.request.ImageRequest

/**
 * Values being edited in [EditTripDialog].
 *
 * @param tripId The trip the changes apply to.
 * @param timezone IANA timezone ID, or `null` for the app default.
 */
data class TripEditForm(
    val tripId: Int,
    val title: String,
    val imageUri: String?,
    val timezone: String?,
) {
    constructor(trip: Trip) : this(trip.id, trip.title, trip.imageUri, trip.defaultTimezone)

    val isValid: Boolean get() = title.isNotBlank()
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

/** Dialog for creating a trip. */
@Composable
internal fun AddTripDialog(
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

/** Dialog for editing an existing trip, driven by a [TripEditForm]. */
@Composable
internal fun EditTripDialog(
    form: TripEditForm,
    onFormChange: (TripEditForm) -> Unit,
    onSave: () -> Unit,
    onDismiss: () -> Unit,
) {
    TripFormDialog(
        dialogTitle = stringResource(R.string.edit_trip_title),
        dialogIcon = Icons.Outlined.Edit,
        title = form.title,
        onTitleChange = { onFormChange(form.copy(title = it)) },
        imageUri = form.imageUri,
        onImageUriChange = { onFormChange(form.copy(imageUri = it)) },
        timezone = form.timezone,
        onTimezoneChange = { onFormChange(form.copy(timezone = it)) },
        isFormValid = form.isValid,
        onSave = onSave,
        onDismiss = onDismiss,
    )
}

/** Confirmation dialog shown before permanently deleting a trip. */
@Composable
internal fun DeleteTripConfirmationDialog(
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
