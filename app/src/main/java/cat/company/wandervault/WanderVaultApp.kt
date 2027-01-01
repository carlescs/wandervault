package cat.company.wandervault

import android.app.Application
import cat.company.wandervault.data.di.dataModule
import cat.company.wandervault.data.notification.AlarmTripReminderScheduler
import cat.company.wandervault.data.notification.TripNotifications
import cat.company.wandervault.domain.di.domainModule
import cat.company.wandervault.ui.di.presentationModule
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.koin.android.ext.android.get
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.startKoin

class WanderVaultApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        startKoin {
            androidContext(this@WanderVaultApplication)
            modules(dataModule, domainModule, presentationModule)
        }
        TripNotifications.createChannel(this)
        get<AlarmTripReminderScheduler>().start(CoroutineScope(SupervisorJob() + Dispatchers.Default))
    }
}
