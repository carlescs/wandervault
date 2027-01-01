package cat.company.wandervault.ui.screens

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import cat.company.wandervault.domain.repository.AppPreferencesRepository
import cat.company.wandervault.domain.repository.TripReminderScheduler
import cat.company.wandervault.domain.usecase.GenerateTripDescriptionUseCase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Holds the current app-wide settings state and handles user interactions.
 *
 * @param appPreferences Repository for reading and persisting app-wide preferences.
 * @param generateTripDescriptionUseCase Use-case used to check whether Gemini Nano is supported
 *   by this device (hardware check, independent of user preference). The check is performed
 *   asynchronously on init and populates [SettingsUiState.aiDeviceSupport].
 * @param reminderScheduler Shows or stops trip reminders when they are turned on or off.
 */
class SettingsViewModel(
    private val appPreferences: AppPreferencesRepository,
    private val generateTripDescriptionUseCase: GenerateTripDescriptionUseCase,
    private val reminderScheduler: TripReminderScheduler,
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        SettingsUiState(
            defaultTimezone = appPreferences.getDefaultTimezone(),
            aiLanguage = appPreferences.getAiLanguage(),
            aiEnabled = appPreferences.getAiEnabled(),
            notificationsEnabled = appPreferences.getNotificationsEnabled(),
            appLockEnabled = appPreferences.appLockEnabled.value,
        ),
    )
    val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()

    init {
        // Check whether the device hardware supports Gemini Nano, independently of the user's
        // AI preference, so the Settings UI can show the correct state.
        viewModelScope.launch {
            val support = try {
                if (generateTripDescriptionUseCase.isDeviceSupported()) {
                    AiDeviceSupport.SUPPORTED
                } else {
                    AiDeviceSupport.UNSUPPORTED
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "AI device support check failed; assuming unsupported", e)
                AiDeviceSupport.UNSUPPORTED
            }
            _uiState.update { it.copy(aiDeviceSupport = support) }
        }
    }

    /**
     * Persists the selected [zoneId] as the app-wide default timezone.
     * Passing `null` reverts to the device default.
     */
    fun onDefaultTimezoneChange(zoneId: String?) {
        appPreferences.setDefaultTimezone(zoneId)
        _uiState.update { it.copy(defaultTimezone = zoneId) }
    }

    /**
     * Persists the selected [languageTag] as the preferred language for AI-generated content.
     * Passing `null` reverts to the device default language.
     */
    fun onAiLanguageChange(languageTag: String?) {
        appPreferences.setAiLanguage(languageTag)
        _uiState.update { it.copy(aiLanguage = languageTag) }
    }

    /**
     * Enables or disables all AI features app-wide.
     */
    fun onAiEnabledChange(enabled: Boolean) {
        appPreferences.setAiEnabled(enabled)
        _uiState.update { it.copy(aiEnabled = enabled) }
    }

    /**
     * Turns trip reminders on or off.
     *
     * On Android 13+ the caller must obtain [android.Manifest.permission.POST_NOTIFICATIONS]
     * before calling this with [enabled] = `true`.
     */
    fun onNotificationsEnabledChange(enabled: Boolean) {
        appPreferences.setNotificationsEnabled(enabled)
        _uiState.update { it.copy(notificationsEnabled = enabled) }
        viewModelScope.launch { reminderScheduler.refresh() }
    }

    /**
     * Turns reminders off in the settings when the system doesn't let the app post notifications.
     * Call this when the screen is shown so the toggle stays in sync if the user changes the
     * permission from the system settings.
     */
    fun onNotificationPermissionChecked(granted: Boolean) {
        if (!granted && _uiState.value.notificationsEnabled) onNotificationsEnabledChange(false)
    }

    /** Turns the app lock on or off. Only turn it on when the phone has a screen lock. */
    fun onAppLockEnabledChange(enabled: Boolean) {
        appPreferences.setAppLockEnabled(enabled)
        _uiState.update { it.copy(appLockEnabled = enabled) }
    }

    companion object {
        private const val TAG = "SettingsViewModel"
    }
}

data class SettingsUiState(
    /** The IANA timezone ID selected as the app-wide default, or `null` for device default. */
    val defaultTimezone: String? = null,
    /** The BCP-47 language tag selected for AI-generated content, or `null` for device default. */
    val aiLanguage: String? = null,
    /** Whether the user has enabled AI features. */
    val aiEnabled: Boolean = true,
    /**
     * Hardware support state for Gemini Nano. Starts as [AiDeviceSupport.CHECKING] while the
     * async check is in progress, then resolves to [AiDeviceSupport.SUPPORTED] or
     * [AiDeviceSupport.UNSUPPORTED].
     */
    val aiDeviceSupport: AiDeviceSupport = AiDeviceSupport.CHECKING,
    /** Whether the user has enabled trip approach notifications. */
    val notificationsEnabled: Boolean = true,
    /** Whether opening the app requires the phone's screen lock. */
    val appLockEnabled: Boolean = false,
)

/** Hardware-support state for Gemini Nano on the current device. */
enum class AiDeviceSupport {
    /** The async hardware check is still in progress. */
    CHECKING,

    /** The device supports Gemini Nano (model is available or downloadable). */
    SUPPORTED,

    /** The device does not support Gemini Nano. */
    UNSUPPORTED,
}
