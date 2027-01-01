package cat.company.wandervault.ui.screens

import android.os.SystemClock
import androidx.lifecycle.ViewModel
import cat.company.wandervault.domain.repository.AppPreferencesRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Decides when the app asks for the phone's screen lock: when it is opened, and when the user comes
 * back after being away for [GRACE_PERIOD_MS]. Shorter absences don't lock it, so that taking a
 * photo or picking a file doesn't interrupt the user.
 *
 * @param preferences Holds whether the app lock is turned on.
 * @param elapsedRealtime Milliseconds on a clock that the user can't change.
 */
class AppLockViewModel(
    private val preferences: AppPreferencesRepository,
    private val elapsedRealtime: () -> Long = SystemClock::elapsedRealtime,
) : ViewModel() {

    private val _isLocked = MutableStateFlow(preferences.appLockEnabled.value)

    /** Whether the app's content must be hidden until the user unlocks it. */
    val isLocked: StateFlow<Boolean> = _isLocked.asStateFlow()

    /** Whether the app lock is turned on, in which case the app is also hidden from recent apps. */
    val isEnabled: StateFlow<Boolean> = preferences.appLockEnabled

    private var leftAt: Long? = null

    /** Call when the app goes to the background. */
    fun onAppLeft() {
        leftAt = elapsedRealtime()
    }

    /** Call when the app comes back to the foreground. */
    fun onAppEntered() {
        val awayFor = elapsedRealtime() - (leftAt ?: return)
        leftAt = null
        if (preferences.appLockEnabled.value && awayFor >= GRACE_PERIOD_MS) _isLocked.value = true
    }

    /** Call when the user has passed the phone's screen lock. */
    fun onUnlocked() {
        // Entering a PIN takes place outside the app and doesn't count as leaving it.
        leftAt = null
        _isLocked.value = false
    }

    internal companion object {
        const val GRACE_PERIOD_MS = 60_000L
    }
}
