package cat.company.wandervault

import android.app.Application
import cat.company.wandervault.domain.repository.BackupRepository
import cat.company.wandervault.domain.repository.TripDescriptionRepository
import cat.company.wandervault.domain.repository.TripReminderScheduler
import cat.company.wandervault.domain.usecase.CreateBackupUseCase
import cat.company.wandervault.domain.usecase.GenerateTripDescriptionUseCase
import cat.company.wandervault.domain.usecase.RestoreBackupUseCase
import cat.company.wandervault.ui.screens.AiDeviceSupport
import cat.company.wandervault.ui.screens.DataAdminUiState
import cat.company.wandervault.ui.screens.DataAdminViewModel
import cat.company.wandervault.ui.screens.SettingsViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.IOException

/** Tests the settings and the data administration screen that opens from them. */
class SettingsViewModelTest {

    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    private val preferences = FakeAppPreferences()
    private var reminderRefreshes = 0

    private fun viewModel(isSupported: suspend () -> Boolean = { true }) = SettingsViewModel(
        appPreferences = preferences,
        generateTripDescriptionUseCase = GenerateTripDescriptionUseCase(
            object : TripDescriptionRepository by unused() {
                override suspend fun isDeviceSupported(): Boolean = isSupported()
            },
        ),
        reminderScheduler = object : TripReminderScheduler {
            override suspend fun refresh() {
                reminderRefreshes++
            }
        },
    )

    @Test
    fun `changes are stored and shown`() {
        val viewModel = viewModel()

        viewModel.onDefaultTimezoneChange("Asia/Tokyo")
        viewModel.onAiLanguageChange("ca")
        viewModel.onAiEnabledChange(false)
        viewModel.onAppLockEnabledChange(true)

        // A new ViewModel only knows what was stored.
        for (state in listOf(viewModel.uiState.value, viewModel().uiState.value)) {
            assertEquals("Asia/Tokyo", state.defaultTimezone)
            assertEquals("ca", state.aiLanguage)
            assertFalse(state.aiEnabled)
            assertTrue(state.appLockEnabled)
        }
    }

    @Test
    fun `a failing AI check counts as unsupported`() {
        assertEquals(AiDeviceSupport.SUPPORTED, viewModel().uiState.value.aiDeviceSupport)
        assertEquals(AiDeviceSupport.UNSUPPORTED, viewModel { false }.uiState.value.aiDeviceSupport)
        assertEquals(AiDeviceSupport.UNSUPPORTED, viewModel { throw IOException() }.uiState.value.aiDeviceSupport)
    }

    @Test
    fun `reminders are rescheduled when turned off, and go off without permission`() {
        val viewModel = viewModel()

        viewModel.onNotificationPermissionChecked(granted = true)
        assertTrue(preferences.getNotificationsEnabled())
        assertEquals(0, reminderRefreshes)

        viewModel.onNotificationPermissionChecked(granted = false)
        assertFalse(preferences.getNotificationsEnabled())
        assertFalse(viewModel.uiState.value.notificationsEnabled)
        assertEquals(1, reminderRefreshes)
    }

    @Test
    fun `backup and restore report how they ended`() {
        var result = Result.success(Unit)
        val repository = object : BackupRepository {
            override suspend fun createBackup(outputUri: String) = result
            override suspend fun restoreBackup(inputUri: String) = result
        }
        val viewModel = DataAdminViewModel(Application(), CreateBackupUseCase(repository), RestoreBackupUseCase(repository))

        viewModel.onBackup("content://backup")
        assertEquals(DataAdminUiState.BackupSuccess, viewModel.uiState.value)
        viewModel.onRestore("content://backup")
        assertEquals(DataAdminUiState.RestoreSuccess, viewModel.uiState.value)

        result = Result.failure(IOException("disk full"))
        viewModel.onBackup("content://backup")
        assertEquals(DataAdminUiState.BackupError("disk full"), viewModel.uiState.value)
        viewModel.onRestore("content://backup")
        assertEquals(DataAdminUiState.RestoreError("disk full"), viewModel.uiState.value)

        viewModel.onDismissMessage()
        assertEquals(DataAdminUiState.Idle, viewModel.uiState.value)
    }
}
