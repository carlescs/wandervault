package cat.company.wandervault.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.NotificationsNone
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenu
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cat.company.wandervault.R
import cat.company.wandervault.ui.theme.WanderVaultTheme
import org.koin.androidx.compose.koinViewModel
import java.time.ZoneId
import java.util.Locale

/** BCP-47 language tags available for AI-generated content. */
internal val AI_LANGUAGE_TAGS = listOf(
    "ar",
    "de",
    "en",
    "es",
    "fr",
    "it",
    "ja",
    "ko",
    "nl",
    "pt",
    "ru",
    "zh",
)

/**
 * Settings screen.
 *
 * Displays app-wide settings grouped into sections. Exposes:
 * - An app-wide default timezone selector under the "General" section.
 * - An AI language selector under the "AI" section.
 * - A notifications toggle under the "Notifications" section.
 * - An app lock toggle under the "Security" section.
 * - A "Data Administration" entry that opens the backup/restore flow.
 *
 * @param onNavigateUp Called when the user taps the back button.
 * @param onNavigateToDataAdmin Called when the user taps the Data Administration row.
 * @param modifier Optional [Modifier].
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onNavigateUp: () -> Unit,
    onNavigateToDataAdmin: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: SettingsViewModel = koinViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current

    // Sync toggle with runtime permission state each time the screen is shown.
    LaunchedEffect(Unit) {
        viewModel.onNotificationPermissionChecked(
            granted = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED,
        )
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        viewModel.onNotificationsEnabledChange(granted)
    }

    SettingsContent(
        uiState = uiState,
        onNavigateUp = onNavigateUp,
        onNavigateToDataAdmin = onNavigateToDataAdmin,
        onDefaultTimezoneChange = viewModel::onDefaultTimezoneChange,
        onAiEnabledChange = viewModel::onAiEnabledChange,
        onAiLanguageChange = viewModel::onAiLanguageChange,
        onNotificationsEnabledChange = { enabled ->
            if (enabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                viewModel.onNotificationsEnabledChange(enabled)
            }
        },
        onAppLockEnabledChange = { enabled ->
            if (enabled && !context.hasScreenLock()) {
                Toast.makeText(context, R.string.settings_app_lock_no_screen_lock, Toast.LENGTH_LONG).show()
            } else {
                viewModel.onAppLockEnabledChange(enabled)
            }
        },
        modifier = modifier,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SettingsContent(
    uiState: SettingsUiState,
    onNavigateUp: () -> Unit,
    onNavigateToDataAdmin: () -> Unit,
    onDefaultTimezoneChange: (String?) -> Unit = {},
    onAiEnabledChange: (Boolean) -> Unit = {},
    onAiLanguageChange: (String?) -> Unit = {},
    onNotificationsEnabledChange: (Boolean) -> Unit = {},
    onAppLockEnabledChange: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_title)) },
                navigationIcon = {
                    IconButton(onClick = onNavigateUp) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.settings_navigate_up),
                        )
                    }
                },
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState()),
        ) {
            // ── General section ────────────────────────────────────────────
            Text(
                text = stringResource(R.string.settings_section_general),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
            HorizontalDivider()
            AppTimezoneRow(
                currentTimezone = uiState.defaultTimezone,
                onTimezoneChange = onDefaultTimezoneChange,
            )
            HorizontalDivider()

            // ── AI section ─────────────────────────────────────────────────
            Text(
                text = stringResource(R.string.settings_section_ai),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
            HorizontalDivider()
            when (uiState.aiDeviceSupport) {
                AiDeviceSupport.CHECKING -> Unit // keep section empty while the check is running
                AiDeviceSupport.UNSUPPORTED -> AiUnavailableRow()
                AiDeviceSupport.SUPPORTED -> {
                    AiEnabledRow(
                        enabled = uiState.aiEnabled,
                        onEnabledChange = onAiEnabledChange,
                    )
                    if (uiState.aiEnabled) {
                        HorizontalDivider()
                        AiLanguageRow(
                            currentLanguageTag = uiState.aiLanguage,
                            onLanguageChange = onAiLanguageChange,
                        )
                    }
                }
            }
            HorizontalDivider()

            // ── Notifications section ──────────────────────────────────────
            Text(
                text = stringResource(R.string.settings_section_notifications),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
            HorizontalDivider()
            SettingsSwitchRow(
                icon = Icons.Default.NotificationsNone,
                label = stringResource(R.string.settings_notifications_label),
                subtitle = stringResource(R.string.settings_notifications_subtitle),
                enabled = uiState.notificationsEnabled,
                onEnabledChange = onNotificationsEnabledChange,
            )
            HorizontalDivider()

            // ── Security section ───────────────────────────────────────────
            Text(
                text = stringResource(R.string.settings_section_security),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
            HorizontalDivider()
            SettingsSwitchRow(
                icon = Icons.Default.Lock,
                label = stringResource(R.string.settings_app_lock_label),
                subtitle = stringResource(R.string.settings_app_lock_subtitle),
                enabled = uiState.appLockEnabled,
                onEnabledChange = onAppLockEnabledChange,
            )
            HorizontalDivider()

            // ── Data section ───────────────────────────────────────────────
            Text(
                text = stringResource(R.string.settings_section_data),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
            HorizontalDivider()
            // Data Administration row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(role = Role.Button, onClick = onNavigateToDataAdmin)
                    .padding(horizontal = 16.dp, vertical = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    Icons.Default.Storage,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(24.dp),
                )
                Spacer(modifier = Modifier.width(16.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.settings_data_admin_title),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    Text(
                        text = stringResource(R.string.settings_data_admin_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Icon(
                    Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            HorizontalDivider()
        }
    }
}

/**
 * A settings row that lets the user pick the app-wide default timezone from a dialog.
 *
 * The device's current default timezone is always shown as the "no preference" option.
 */
@Composable
private fun AppTimezoneRow(
    currentTimezone: String?,
    onTimezoneChange: (String?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val deviceDefault = remember { ZoneId.systemDefault().id }
    var showPicker by rememberSaveable { mutableStateOf(false) }
    val displayValue = currentTimezone ?: stringResource(R.string.trip_timezone_device_default, deviceDefault)

    if (showPicker) {
        TimezonePickerDialog(
            selectedZoneId = currentTimezone,
            isDeviceDefaultSelected = currentTimezone == null,
            onTimezoneSelected = { zoneId ->
                onTimezoneChange(zoneId)
                showPicker = false
            },
            onDismiss = { showPicker = false },
        )
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            Icons.Default.Schedule,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(24.dp),
        )
        Spacer(modifier = Modifier.width(16.dp))
        Box(modifier = Modifier.weight(1f)) {
            OutlinedTextField(
                value = displayValue,
                onValueChange = {},
                readOnly = true,
                label = { Text(stringResource(R.string.settings_default_timezone_label)) },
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
}

/**
 * A settings row with a toggle for enabling or disabling all AI features.
 */
@Composable
private fun AiEnabledRow(
    enabled: Boolean,
    onEnabledChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val label = stringResource(R.string.settings_ai_enabled_label)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable(
                role = Role.Switch,
                onClick = { onEnabledChange(!enabled) },
            )
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            Icons.Default.SmartToy,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(24.dp),
        )
        Spacer(modifier = Modifier.width(16.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge,
            )
            Text(
                text = stringResource(R.string.settings_ai_enabled_subtitle),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(
            checked = enabled,
            onCheckedChange = onEnabledChange,
            modifier = Modifier.semantics { contentDescription = label },
        )
    }
}

/**
 * A settings row shown when Gemini Nano is not available on this device.
 */
@Composable
private fun AiUnavailableRow(modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            Icons.Default.SmartToy,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(24.dp),
        )
        Spacer(modifier = Modifier.width(16.dp))
        Text(
            text = stringResource(R.string.settings_ai_device_unavailable),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * A settings row that lets the user pick the preferred language for AI-generated content
 * using a combo box.
 *
 * The device's current default language is always shown as the "no preference" option.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AiLanguageRow(
    currentLanguageTag: String?,
    onLanguageChange: (String?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val deviceLocale = LocalConfiguration.current.locales[0]
    val deviceDefaultLanguage = deviceLocale.getDisplayLanguage(deviceLocale)
        .replaceFirstChar { it.titlecase(deviceLocale) }
    val deviceDefaultLabel = stringResource(
        R.string.settings_ai_language_device_default,
        deviceDefaultLanguage,
    )
    val displayValue = if (currentLanguageTag != null) {
        Locale.forLanguageTag(currentLanguageTag).getDisplayLanguage(deviceLocale)
            .replaceFirstChar { it.titlecase(deviceLocale) }
    } else {
        deviceDefaultLabel
    }

    var expanded by rememberSaveable { mutableStateOf(false) }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            Icons.Default.AutoAwesome,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(24.dp),
        )
        Spacer(modifier = Modifier.width(16.dp))
        ExposedDropdownMenuBox(
            expanded = expanded,
            onExpandedChange = { expanded = it },
            modifier = Modifier.weight(1f),
        ) {
            OutlinedTextField(
                value = displayValue,
                onValueChange = {},
                readOnly = true,
                label = { Text(stringResource(R.string.settings_ai_language_label)) },
                trailingIcon = {
                    ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded)
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable),
                singleLine = true,
            )
            ExposedDropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false },
            ) {
                DropdownMenuItem(
                    text = { Text(deviceDefaultLabel) },
                    onClick = {
                        onLanguageChange(null)
                        expanded = false
                    },
                )
                AI_LANGUAGE_TAGS.forEach { tag ->
                    val label = Locale.forLanguageTag(tag)
                        .getDisplayLanguage(deviceLocale)
                        .replaceFirstChar { it.titlecase(deviceLocale) }
                    DropdownMenuItem(
                        text = { Text(label) },
                        onClick = {
                            onLanguageChange(tag)
                            expanded = false
                        },
                    )
                }
            }
        }
    }
}

/**
 * A settings row with an icon, a [label], a [subtitle] and a toggle.
 */
@Composable
private fun SettingsSwitchRow(
    icon: ImageVector,
    label: String,
    subtitle: String,
    enabled: Boolean,
    onEnabledChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable(
                role = Role.Switch,
                onClick = { onEnabledChange(!enabled) },
            )
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(24.dp),
        )
        Spacer(modifier = Modifier.width(16.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(
            checked = enabled,
            onCheckedChange = onEnabledChange,
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun SettingsScreenPreview() {
    WanderVaultTheme {
        SettingsContent(
            uiState = SettingsUiState(
                defaultTimezone = "Europe/London",
                aiLanguage = "en",
                aiEnabled = true,
                aiDeviceSupport = AiDeviceSupport.SUPPORTED,
                notificationsEnabled = true,
            ),
            onNavigateUp = {},
            onNavigateToDataAdmin = {},
        )
    }
}
