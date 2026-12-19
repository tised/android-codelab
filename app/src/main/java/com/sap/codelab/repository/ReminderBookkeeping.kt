package com.sap.codelab.repository

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.sap.codelab.reminders.ReminderRegion

@Entity(tableName = "reminder_bookkeeping")
internal data class ReminderBookkeeping(
    @PrimaryKey val id: Long,
    val registered: Boolean = false,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val radiusMeters: Int? = null,
    val confirmed: Boolean = false,
    val posted: Boolean = false
) {
    fun matches(region: ReminderRegion): Boolean =
        registered && confirmed && latitude == region.location.latitude &&
            longitude == region.location.longitude && radiusMeters == region.radiusMeters
}
