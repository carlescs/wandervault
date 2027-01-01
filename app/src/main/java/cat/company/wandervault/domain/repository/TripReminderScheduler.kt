package cat.company.wandervault.domain.repository

/** Shows trip reminders at the right time. */
interface TripReminderScheduler {
    /**
     * Shows the reminders that are due and plans the next one. When the user has turned reminders
     * off, cancels what was planned and dismisses the reminders on screen instead.
     *
     * Call this after the setting, the notification permission or the device's clock changes.
     * Changes to trips are picked up automatically while the app is running.
     */
    suspend fun refresh()
}
