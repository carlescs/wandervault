package cat.company.wandervault.data.di

import androidx.room.Room
import cat.company.wandervault.data.local.WanderVaultDatabase
import cat.company.wandervault.data.mlkit.DocumentSummaryRepositoryImpl
import cat.company.wandervault.data.mlkit.TextRecognitionRepositoryImpl
import cat.company.wandervault.data.mlkit.TranslationRepositoryImpl
import cat.company.wandervault.data.mlkit.TripDescriptionRepositoryImpl
import cat.company.wandervault.data.notification.AlarmTripReminderScheduler
import cat.company.wandervault.data.repository.ActivityRepositoryImpl
import cat.company.wandervault.data.repository.AppPreferencesRepositoryImpl
import cat.company.wandervault.data.repository.BackupRepositoryImpl
import cat.company.wandervault.data.repository.DestinationRepositoryImpl
import cat.company.wandervault.data.repository.ImageRepositoryImpl
import cat.company.wandervault.data.repository.TransportRepositoryImpl
import cat.company.wandervault.data.repository.TripChatRepositoryImpl
import cat.company.wandervault.data.repository.TripDocumentRepositoryImpl
import cat.company.wandervault.data.repository.TripRepositoryImpl
import cat.company.wandervault.domain.repository.ActivityRepository
import cat.company.wandervault.domain.repository.AppPreferencesRepository
import cat.company.wandervault.domain.repository.BackupRepository
import cat.company.wandervault.domain.repository.DocumentSummaryRepository
import cat.company.wandervault.domain.repository.DestinationRepository
import cat.company.wandervault.data.repository.HotelRepositoryImpl
import cat.company.wandervault.domain.repository.HotelRepository
import cat.company.wandervault.domain.repository.ImageRepository
import cat.company.wandervault.domain.repository.TransportRepository
import cat.company.wandervault.domain.repository.TextRecognitionRepository
import cat.company.wandervault.domain.repository.TranslationRepository
import cat.company.wandervault.domain.repository.TripChatRepository
import cat.company.wandervault.domain.repository.TripDescriptionRepository
import cat.company.wandervault.domain.repository.TripDocumentRepository
import cat.company.wandervault.domain.repository.TripReminderScheduler
import cat.company.wandervault.domain.repository.TripRepository
import org.koin.android.ext.koin.androidContext
import org.koin.dsl.bind
import org.koin.dsl.module

val dataModule = module {
    single {
        Room.databaseBuilder(
            androidContext(),
            WanderVaultDatabase::class.java,
            WanderVaultDatabase.DATABASE_NAME,
        ).addMigrations(*WanderVaultDatabase.ALL_MIGRATIONS).build()
    }
    single { get<WanderVaultDatabase>().tripDao() }
    single { get<WanderVaultDatabase>().destinationDao() }
    single { get<WanderVaultDatabase>().transportDao() }
    single { get<WanderVaultDatabase>().transportLegDao() }
    single { get<WanderVaultDatabase>().hotelDao() }
    single { get<WanderVaultDatabase>().tripDocumentFolderDao() }
    single { get<WanderVaultDatabase>().tripDocumentDao() }
    single { get<WanderVaultDatabase>().activityDao() }
    single { get<WanderVaultDatabase>().tripChatDao() }
    single<TripRepository> { TripRepositoryImpl(get(), get(), get()) }
    single<DestinationRepository> { DestinationRepositoryImpl(get(), get(), get()) }
    single<TransportRepository> { TransportRepositoryImpl(get(), get()) }
    single<HotelRepository> { HotelRepositoryImpl(get()) }
    single<ActivityRepository> { ActivityRepositoryImpl(get()) }
    single<TripDocumentRepository> { TripDocumentRepositoryImpl(androidContext(), get(), get()) }
    single<TripChatRepository> { TripChatRepositoryImpl(get()) }
    single<ImageRepository> { ImageRepositoryImpl(androidContext()) }
    single<TripDescriptionRepository> { TripDescriptionRepositoryImpl(get()) }
    single<DocumentSummaryRepository> { DocumentSummaryRepositoryImpl(androidContext(), get()) }
    single<TranslationRepository> { TranslationRepositoryImpl() }
    single<TextRecognitionRepository> { TextRecognitionRepositoryImpl(androidContext()) }
    single<BackupRepository> { BackupRepositoryImpl(androidContext(), get()) }
    single<AppPreferencesRepository> { AppPreferencesRepositoryImpl(androidContext()) }
    single {
        AlarmTripReminderScheduler(
            context = androidContext(),
            preferences = get(),
            tripRepository = get(),
            destinationRepository = get(),
            hotelRepository = get(),
        )
    } bind TripReminderScheduler::class
}
