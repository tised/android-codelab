package com.sap.codelab.reminders

import android.content.Context

internal class ReminderPreferences(context: Context) {
    private val warnings = context.getSharedPreferences("reminder_warnings", Context.MODE_PRIVATE)

    val capacityWarningSuppressed: Boolean
        get() = warnings.getBoolean("suppress_capacity_warning", false)

    fun suppressCapacityWarning() {
        warnings.edit().putBoolean("suppress_capacity_warning", true).apply()
    }
}
