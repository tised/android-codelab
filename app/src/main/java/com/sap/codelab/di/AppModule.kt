package com.sap.codelab.di

import android.content.Context
import androidx.room.Room
import com.sap.codelab.location.CurrentLocationProvider
import com.sap.codelab.location.PlayServicesCurrentLocationProvider
import com.sap.codelab.reminders.GeofenceGateway
import com.sap.codelab.reminders.GeolocationNotificationManager
import com.sap.codelab.reminders.MemoNotificationPublisher
import com.sap.codelab.reminders.PlayServicesGeofenceGateway
import com.sap.codelab.reminders.ReminderCapabilities
import com.sap.codelab.reminders.ReminderNotifications
import com.sap.codelab.reminders.ReminderPreferences
import com.sap.codelab.reminders.ReminderReconcileWorker
import com.sap.codelab.repository.Database
import com.sap.codelab.repository.IMemoRepository
import com.sap.codelab.repository.Repository
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers

@Module
@InstallIn(SingletonComponent::class)
internal object AppModule {
    @Provides
    @Singleton
    fun database(@ApplicationContext context: Context): Database =
        Room.databaseBuilder(context, Database::class.java, "codelab")
            .addMigrations(Database.MIGRATION_1_2).build()

    @Provides
    @Singleton
    fun repository(database: Database, @ApplicationContext context: Context): IMemoRepository =
        Repository(database) { ReminderReconcileWorker.enqueue(context); Unit }

    @Provides
    @Singleton
    fun notifications(@ApplicationContext context: Context): ReminderNotifications =
        MemoNotificationPublisher(context)

    @Provides
    @Singleton
    fun gateway(@ApplicationContext context: Context): GeofenceGateway = PlayServicesGeofenceGateway(context)

    @Provides
    @Singleton
    fun preferences(@ApplicationContext context: Context): ReminderPreferences = ReminderPreferences(context)

    @Provides
    @Singleton
    fun capabilities(@ApplicationContext context: Context, notifications: ReminderNotifications) =
        ReminderCapabilities(context, notifications)

    @Provides
    @Singleton
    fun reminders(
        repository: IMemoRepository,
        gateway: GeofenceGateway,
        notifications: ReminderNotifications,
        preferences: ReminderPreferences,
        capabilities: ReminderCapabilities
    ) = GeolocationNotificationManager(repository, gateway, notifications, preferences, capabilities::missingReason)

    @Provides
    fun ioDispatcher(): CoroutineDispatcher = Dispatchers.IO

    @Provides
    fun currentLocationProvider(@ApplicationContext context: Context): CurrentLocationProvider =
        PlayServicesCurrentLocationProvider(context)
}
