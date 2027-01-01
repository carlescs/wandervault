package cat.company.wandervault.domain.repository

import kotlinx.coroutines.flow.StateFlow

/**
 * Repository for app-wide user preferences that persist across sessions.
 */
interface AppPreferencesRepository {
    /**
     * Returns the IANA timezone ID chosen by the user as the app-wide default, or `null` if the
     * user has not set a preference (meaning the device timezone should be used).
     */
    fun getDefaultTimezone(): String?

    /**
     * Persists [zoneId] as the app-wide default timezone.  Pass `null` to revert to the device
     * default.
     */
    fun setDefaultTimezone(zoneId: String?)

    /**
     * Returns the BCP-47 language tag chosen by the user for AI-generated content, or `null` if
     * the user has not set a preference (meaning the device language should be used).
     */
    fun getAiLanguage(): String?

    /**
     * Persists [languageTag] as the preferred language for AI-generated content.
     * Pass `null` to revert to the device default language.
     */
    fun setAiLanguage(languageTag: String?)

    /**
     * Returns whether the user has enabled AI features, defaulting to `true`.
     */
    fun getAiEnabled(): Boolean

    /**
     * Persists whether AI features are enabled.
     */
    fun setAiEnabled(enabled: Boolean)

    /**
     * Returns whether the user has enabled trip approach notifications, defaulting to `true`.
     */
    fun getNotificationsEnabled(): Boolean

    /**
     * Persists whether trip approach notifications are enabled.
     */
    fun setNotificationsEnabled(enabled: Boolean)

    /** Whether opening the app requires the phone's screen lock, `false` by default. */
    val appLockEnabled: StateFlow<Boolean>

    /** Persists whether opening the app requires the phone's screen lock. */
    fun setAppLockEnabled(enabled: Boolean)
}
