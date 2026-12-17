package com.sap.codelab.view.create

import android.app.Application
import android.Manifest
import android.provider.Settings
import android.content.Context
import android.content.pm.PackageManager
import androidx.appcompat.app.AppCompatActivity
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.sap.codelab.R
import com.sap.codelab.model.Memo
import com.sap.codelab.reminders.ReminderCapabilities
import com.sap.codelab.reminders.ReminderNotifications
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements

@Implements(GoogleApiAvailability::class)
class AvailablePlayServicesShadow {
    @Implementation
    fun isGooglePlayServicesAvailable(context: Context): Int = ConnectionResult.SUCCESS
}

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [33], shadows = [AvailablePlayServicesShadow::class])
class ReminderPermissionControllerTest {
    private val notifications = object : ReminderNotifications {
        override fun canPost() = true
        override fun post(memo: Memo) = true
        override fun cancel(id: Long) = Unit
    }

    @Test fun firstRequestAndOrdinaryDenialUseRuntimePermission() {
        assertTrue(shouldRequestPermission(false, false, false))
        assertTrue(shouldRequestPermission(true, true, false))
        assertFalse(shouldRequestPermission(true, false, false))
        assertTrue(shouldRequestPermission(true, false, true))
    }

    @Test fun notificationPermissionIsRequestedBeforeBackgroundLocation() {
        assertEquals(R.string.reminders_notification_permission,
            nextPermissionFix(R.string.reminders_background_permission, true))
        assertEquals(R.string.reminders_background_permission,
            nextPermissionFix(R.string.reminders_background_permission, false))
        assertEquals(R.string.reminders_precise_permission,
            nextPermissionFix(R.string.reminders_precise_permission, true))
        assertEquals(R.string.reminders_location_disabled,
            nextPermissionFix(R.string.reminders_location_disabled, true))
        assertNull(nextPermissionFix(null, false))
    }

    @Test fun saveDialogExplainsNotificationIsRequestedFirstOnlyWhenApplicable() {
        val context = RuntimeEnvironment.getApplication()
        val reason = R.string.reminders_background_permission
        val message = permissionDialogMessage(context, reason, notificationMissing = true,
            notificationPermissionMissing = true)
        assertTrue(message.contains(context.getString(reason)))
        assertTrue(message.contains("Fix permissions will request notification access first."))
        val blockedChannel = permissionDialogMessage(context, reason, notificationMissing = true)
        assertTrue(blockedChannel.contains("Notifications will not appear until you enable them."))
        assertFalse(blockedChannel.contains("request notification access first"))
    }

    @Test fun foregroundFixRequestsBothLocationPermissionsOnFirstAttempt() {
        val context = RuntimeEnvironment.getApplication()
        context.getSharedPreferences("permission_requests", 0).edit().clear().commit()
        shadowOf(context).denyPermissions(Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION)
        val lifecycle = Robolectric.buildActivity(AppCompatActivity::class.java)
        val activity = lifecycle.get()
        activity.setTheme(R.style.AppTheme)
        lifecycle.create()
        val controller = ReminderPermissionController(activity, ReminderCapabilities(context, notifications), {}, {})
        lifecycle.start().resume()

        controller.fixForegroundLocation()

        assertArrayEquals(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION),
            shadowOf(activity).lastRequestedPermission.requestedPermissions)
        lifecycle.pause().stop().destroy()
    }

    @Test fun foregroundFixOpensSettingsWhenPreviouslyRequestedAndNoRationale() {
        val context = RuntimeEnvironment.getApplication()
        context.getSharedPreferences("permission_requests", 0).edit().clear()
            .putBoolean(Manifest.permission.ACCESS_FINE_LOCATION, true).commit()
        shadowOf(context).denyPermissions(Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION)
        val lifecycle = Robolectric.buildActivity(AppCompatActivity::class.java)
        val activity = lifecycle.get()
        activity.setTheme(R.style.AppTheme)
        lifecycle.create()
        val controller = ReminderPermissionController(activity, ReminderCapabilities(context, notifications), {}, {})
        lifecycle.start().resume()

        controller.fixForegroundLocation()

        assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            shadowOf(activity).nextStartedActivityForResult.intent.action)
        lifecycle.pause().stop().destroy()
    }

    @Test fun foregroundFixRetriesOrdinaryDenial() {
        val context = RuntimeEnvironment.getApplication()
        context.getSharedPreferences("permission_requests", 0).edit().clear()
            .putBoolean(Manifest.permission.ACCESS_FINE_LOCATION, true).commit()
        shadowOf(context).denyPermissions(Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION)
        shadowOf(context.packageManager).setShouldShowRequestPermissionRationale(
            Manifest.permission.ACCESS_FINE_LOCATION, true)
        val lifecycle = Robolectric.buildActivity(AppCompatActivity::class.java)
        val activity = lifecycle.get()
        activity.setTheme(R.style.AppTheme)
        lifecycle.create()
        val controller = ReminderPermissionController(activity, ReminderCapabilities(context, notifications), {}, {})
        lifecycle.start().resume()

        controller.fixForegroundLocation()

        assertArrayEquals(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION),
            shadowOf(activity).lastRequestedPermission.requestedPermissions)
        lifecycle.pause().stop().destroy()
    }

    @Test fun foregroundFixOffersPreciseUpgradeAfterApproximatePermission() {
        val context = RuntimeEnvironment.getApplication()
        context.getSharedPreferences("permission_requests", 0).edit().clear()
            .putBoolean(Manifest.permission.ACCESS_FINE_LOCATION, true).commit()
        shadowOf(context).denyPermissions(Manifest.permission.ACCESS_FINE_LOCATION)
        shadowOf(context).grantPermissions(Manifest.permission.ACCESS_COARSE_LOCATION)
        shadowOf(context.packageManager).setShouldShowRequestPermissionRationale(
            Manifest.permission.ACCESS_FINE_LOCATION, false)
        val lifecycle = Robolectric.buildActivity(AppCompatActivity::class.java)
        val activity = lifecycle.get()
        activity.setTheme(R.style.AppTheme)
        lifecycle.create()
        val controller = ReminderPermissionController(activity, ReminderCapabilities(context, notifications), {}, {})
        lifecycle.start().resume()

        controller.fixForegroundLocation()

        assertArrayEquals(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION),
            shadowOf(activity).lastRequestedPermission.requestedPermissions)
        lifecycle.pause().stop().destroy()
    }

    @Test fun grantingNotificationsPausesOnlyForMissingBackgroundLocation() {
        val notificationsGranted = mapOf(Manifest.permission.POST_NOTIFICATIONS to true)
        assertTrue(shouldPauseAfterPermission(notificationsGranted, R.string.reminders_background_permission))
        assertFalse(shouldPauseAfterPermission(notificationsGranted, null))
        assertFalse(shouldPauseAfterPermission(notificationsGranted, R.string.reminders_location_disabled))
        assertFalse(shouldPauseAfterPermission(mapOf(Manifest.permission.POST_NOTIFICATIONS to false),
            R.string.reminders_background_permission))
        assertFalse(shouldPauseAfterPermission(mapOf(Manifest.permission.ACCESS_FINE_LOCATION to true),
            R.string.reminders_background_permission))
    }

    @Test fun grantingNotificationsWaitsForAnotherFixBeforeOpeningSettings() {
        val context = RuntimeEnvironment.getApplication()
        shadowOf(context).grantPermissions(Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION)
        shadowOf(context).denyPermissions(Manifest.permission.ACCESS_BACKGROUND_LOCATION,
            Manifest.permission.POST_NOTIFICATIONS)
        context.getSharedPreferences("permission_requests", 0).edit().clear().commit()
        val lifecycle = Robolectric.buildActivity(AppCompatActivity::class.java)
        val activity = lifecycle.get()
        activity.setTheme(R.style.AppTheme)
        lifecycle.create()
        var incomplete = 0
        var ready = 0
        val controller = ReminderPermissionController(activity, ReminderCapabilities(context, notifications),
            { ready++ }, { incomplete++ })
        lifecycle.start().resume()

        controller.fixNext()
        val request = requireNotNull(shadowOf(activity).lastRequestedPermission)
        assertArrayEquals(arrayOf(Manifest.permission.POST_NOTIFICATIONS), request.requestedPermissions)
        shadowOf(activity).nextStartedActivityForResult
        shadowOf(context).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        activity.onRequestPermissionsResult(request.requestCode, request.requestedPermissions,
            intArrayOf(PackageManager.PERMISSION_GRANTED))

        assertEquals(1, incomplete)
        assertEquals(0, ready)
        assertNull(shadowOf(activity).nextStartedActivityForResult)
        controller.fixNext()
        assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            shadowOf(activity).nextStartedActivityForResult.intent.action)
        lifecycle.pause().stop().destroy()
    }
}
