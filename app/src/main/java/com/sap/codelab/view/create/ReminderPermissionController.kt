package com.sap.codelab.view.create

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import com.sap.codelab.R
import com.sap.codelab.reminders.MemoNotificationPublisher
import com.sap.codelab.reminders.ReminderCapabilities

internal fun nextPermissionFix(missingReason: Int?, notificationPermissionMissing: Boolean): Int? =
    if (missingReason == R.string.reminders_background_permission && notificationPermissionMissing) {
        R.string.reminders_notification_permission
    } else missingReason

internal fun shouldRequestPermission(
    requestedBefore: Boolean,
    showRationale: Boolean,
    preciseUpgradeAvailable: Boolean
): Boolean = !requestedBefore || showRationale || preciseUpgradeAvailable

internal fun shouldPauseAfterPermission(result: Map<String, Boolean>, missingReason: Int?): Boolean =
    result[Manifest.permission.POST_NOTIFICATIONS] == true &&
        missingReason == R.string.reminders_background_permission

internal class ReminderPermissionController(
    private val activity: AppCompatActivity,
    private val capabilities: ReminderCapabilities,
    private val onReady: () -> Unit,
    private val onIncomplete: () -> Unit,
    private val onForegroundLocationResult: () -> Unit = {},
    savedState: Bundle? = null
) {
    private val preferences = activity.getSharedPreferences("permission_requests", 0)
    private var foregroundOnly = savedState?.getBoolean("foreground_permission_request") ?: false
    private val preciseUpgradeKey = "${Manifest.permission.ACCESS_FINE_LOCATION}:precise_upgrade"
    private val permissions = activity.registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        clearPreciseUpgradeIfGranted()
        if (foregroundOnly) {
            foregroundOnly = false
            onForegroundLocationResult()
        } else if (result.isNotEmpty() && result.values.all { it }) {
            if (shouldPauseAfterPermission(result, capabilities.missingReason())) {
                onIncomplete()
            } else fixNext()
        } else onIncomplete()
    }
    private val settings = activity.registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        clearPreciseUpgradeIfGranted()
        if (foregroundOnly) {
            foregroundOnly = false
            onForegroundLocationResult()
        } else if (capabilities.missingReason() == null) onReady() else onIncomplete()
    }

    fun fixForegroundLocation() {
        foregroundOnly = true
        if (capabilities.hasPreciseLocation()) {
            foregroundOnly = false
            onForegroundLocationResult()
        } else requestOrSettings(
            Manifest.permission.ACCESS_FINE_LOCATION,
            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
        )
    }

    fun onSaveInstanceState(state: Bundle) {
        state.putBoolean("foreground_permission_request", foregroundOnly)
    }

    fun fixNext() {
        val notificationPermissionMissing = Build.VERSION.SDK_INT >= 33 &&
            !capabilities.granted(Manifest.permission.POST_NOTIFICATIONS)
        when (nextPermissionFix(capabilities.missingReason(), notificationPermissionMissing)) {
            null -> onReady()
            R.string.reminders_precise_permission -> requestOrSettings(
                Manifest.permission.ACCESS_FINE_LOCATION,
                arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
            )
            R.string.reminders_background_permission -> {
                if (Build.VERSION.SDK_INT == 29) {
                    requestOrSettings(Manifest.permission.ACCESS_BACKGROUND_LOCATION,
                        arrayOf(Manifest.permission.ACCESS_BACKGROUND_LOCATION))
                } else openAppSettings()
            }
            R.string.reminders_notification_permission -> {
                if (Build.VERSION.SDK_INT >= 33) requestOrSettings(
                    Manifest.permission.POST_NOTIFICATIONS, arrayOf(Manifest.permission.POST_NOTIFICATIONS)
                )
            }
            R.string.reminders_notifications_blocked -> settings.launch(
                Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, activity.packageName)
                    .putExtra(Settings.EXTRA_CHANNEL_ID, MemoNotificationPublisher.CHANNEL_ID)
            )
            R.string.reminders_location_disabled -> settings.launch(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
            R.string.reminders_play_services_missing -> settings.launch(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:com.google.android.gms"))
            )
            else -> openAppSettings()
        }
    }

    private fun requestOrSettings(permission: String, request: Array<String>) {
        val preciseUpgradeAvailable = permission == Manifest.permission.ACCESS_FINE_LOCATION &&
            capabilities.granted(Manifest.permission.ACCESS_COARSE_LOCATION) &&
            !preferences.getBoolean(preciseUpgradeKey, false)
        if (shouldRequestPermission(preferences.getBoolean(permission, false),
                activity.shouldShowRequestPermissionRationale(permission), preciseUpgradeAvailable)) {
            preferences.edit().putBoolean(permission, true).apply {
                if (preciseUpgradeAvailable) putBoolean(preciseUpgradeKey, true)
            }.apply()
            permissions.launch(request)
        } else openAppSettings()
    }

    private fun clearPreciseUpgradeIfGranted() {
        if (capabilities.hasPreciseLocation()) preferences.edit().remove(preciseUpgradeKey).apply()
    }

    private fun openAppSettings() = settings.launch(
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${activity.packageName}"))
    )
}
