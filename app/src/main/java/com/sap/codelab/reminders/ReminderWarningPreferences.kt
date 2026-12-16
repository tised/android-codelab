package com.sap.codelab.reminders

import android.content.Context

internal class ReminderWarningPreferences(context: Context) {
    private val preferences = context.getSharedPreferences("reminder_warnings", Context.MODE_PRIVATE)
    val capacityWarningSuppressed: Boolean
        get() = preferences.getBoolean("suppress_capacity_warning", false)

    fun suppressCapacityWarning() {
        preferences.edit().putBoolean("suppress_capacity_warning", true).apply()
    }
}
