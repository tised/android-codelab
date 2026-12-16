package com.sap.codelab.repository

import android.app.Application
import com.sap.codelab.reminders.ReminderPreferences
import com.sap.codelab.reminders.GeolocationNotificationManager
import com.sap.codelab.reminders.MemoNotificationPublisher
import com.sap.codelab.reminders.PlayServicesGeofenceGateway
import com.sap.codelab.reminders.ReminderCapabilities
import com.sap.codelab.reminders.ReminderReconcileWorker
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Extension of the Android Application class.
 */
internal class App : Application() {
    val reminderStatus = MutableStateFlow<Int?>(null)
    lateinit var reminders: GeolocationNotificationManager
        private set
    lateinit var capabilities: ReminderCapabilities
        private set

    override fun onCreate() {
        super.onCreate()
        Repository.initialize(this)
        val notifications = MemoNotificationPublisher(this)
        capabilities = ReminderCapabilities(this, notifications)
        reminders = GeolocationNotificationManager(
            Repository, PlayServicesGeofenceGateway(this), notifications,
            ReminderPreferences(this), capabilities::missingReason
        )
        Repository.onChanged = { ReminderReconcileWorker.enqueue(this) }
        ReminderReconcileWorker.enqueue(this)
    }
}