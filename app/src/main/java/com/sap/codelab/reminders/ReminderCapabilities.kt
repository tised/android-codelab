package com.sap.codelab.reminders

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.sap.codelab.R

internal class ReminderCapabilities(
    private val context: Context,
    private val notifications: ReminderNotifications
) {
    fun granted(permission: String) =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    fun hasPreciseLocation(): Boolean = granted(Manifest.permission.ACCESS_FINE_LOCATION)

    fun locationPermissionMissing(): Boolean = !hasPreciseLocation() ||
        (Build.VERSION.SDK_INT >= 29 && !granted(Manifest.permission.ACCESS_BACKGROUND_LOCATION))

    fun notificationPermissionMissing(): Boolean =
        (Build.VERSION.SDK_INT >= 33 && !granted(Manifest.permission.POST_NOTIFICATIONS)) ||
            !notifications.canPost()

    fun missingReason(): Int? = when {
        GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(context) != ConnectionResult.SUCCESS ->
            R.string.reminders_play_services_missing
        !hasPreciseLocation() -> R.string.reminders_precise_permission
        Build.VERSION.SDK_INT >= 29 && !granted(Manifest.permission.ACCESS_BACKGROUND_LOCATION) ->
            R.string.reminders_background_permission
        Build.VERSION.SDK_INT >= 33 && !granted(Manifest.permission.POST_NOTIFICATIONS) ->
            R.string.reminders_notification_permission
        !notifications.canPost() -> R.string.reminders_notifications_blocked
        !LocationManagerCompat.isLocationEnabled(context.getSystemService(LocationManager::class.java)) ->
            R.string.reminders_location_disabled
        else -> null
    }
}
