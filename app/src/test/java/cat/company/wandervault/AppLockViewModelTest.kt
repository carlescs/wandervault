package cat.company.wandervault

import cat.company.wandervault.ui.screens.AppLockViewModel
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppLockViewModelTest {

    private var now = 1_000L
    private val preferences = FakeAppPreferences(appLock = true)

    private fun viewModel() = AppLockViewModel(preferences) { now }

    private fun AppLockViewModel.leaveFor(milliseconds: Long) {
        onAppLeft()
        now += milliseconds
        onAppEntered()
    }

    @Test
    fun `the app opens locked only when the lock is on`() {
        assertTrue(viewModel().isLocked.value)
        preferences.setAppLockEnabled(false)
        assertFalse(viewModel().isLocked.value)
    }

    @Test
    fun `it locks again after a minute away but not before`() {
        val viewModel = viewModel().apply { onUnlocked() }

        viewModel.leaveFor(AppLockViewModel.GRACE_PERIOD_MS - 1)
        assertFalse(viewModel.isLocked.value)

        viewModel.leaveFor(AppLockViewModel.GRACE_PERIOD_MS)
        assertTrue(viewModel.isLocked.value)
    }

    @Test
    fun `short absences don't add up`() {
        val viewModel = viewModel().apply { onUnlocked() }

        repeat(5) { viewModel.leaveFor(AppLockViewModel.GRACE_PERIOD_MS / 2) }

        assertFalse(viewModel.isLocked.value)
    }

    @Test
    fun `taking long to enter the PIN doesn't lock it again`() {
        val viewModel = viewModel()

        viewModel.onAppLeft()
        now += AppLockViewModel.GRACE_PERIOD_MS * 2
        viewModel.onUnlocked()
        viewModel.onAppEntered()

        assertFalse(viewModel.isLocked.value)
    }

    @Test
    fun `leaving doesn't unlock it, and it stays open when the lock is off`() {
        val viewModel = viewModel()
        viewModel.leaveFor(1)
        assertTrue(viewModel.isLocked.value)

        viewModel.onUnlocked()
        preferences.setAppLockEnabled(false)
        viewModel.leaveFor(AppLockViewModel.GRACE_PERIOD_MS * 10)
        assertFalse(viewModel.isLocked.value)
    }
}
