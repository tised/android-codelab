package com.sap.codelab.reminders

import android.content.Context
import java.io.IOException

internal class ReminderPreferences(context: Context) {
    private val preferences = context.getSharedPreferences("geofence_registrations", Context.MODE_PRIVATE)
    private val warnings = context.getSharedPreferences("reminder_warnings", Context.MODE_PRIVATE)

    val capacityWarningSuppressed: Boolean
        get() = warnings.getBoolean("suppress_capacity_warning", false)

    fun suppressCapacityWarning() {
        warnings.edit().putBoolean("suppress_capacity_warning", true).apply()
    }

    fun registrations(): Map<Long, String> = preferences.all.mapNotNull { (key, value) ->
        key.removePrefix("region:").toLongOrNull()?.let { it to value.toString() }
    }.toMap()

    fun remember(region: ReminderRegion, confirmed: Boolean) {
        write(preferences.edit().putString("region:${region.id}",
            if (confirmed) signature(region) else "pending:${signature(region)}"))
    }

    fun forget(ids: List<Long>) {
        val editor = preferences.edit()
        ids.forEach { editor.remove("region:$it") }
        write(editor)
    }

    fun posted(): Set<Long> = preferences.getStringSet("posted", emptySet()).orEmpty()
        .mapNotNull(String::toLongOrNull).toSet()

    fun setPosted(ids: Set<Long>) {
        write(preferences.edit().putStringSet("posted", ids.map(Long::toString).toSet()))
    }

    private fun write(editor: android.content.SharedPreferences.Editor) {
        if (!editor.commit()) throw IOException("Could not persist geofence bookkeeping")
    }

    companion object {
        fun signature(region: ReminderRegion) =
            "${region.location.latitude},${region.location.longitude},${region.radiusMeters}"
    }
}
