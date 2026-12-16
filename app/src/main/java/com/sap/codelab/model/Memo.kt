package com.sap.codelab.model

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Index
import com.sap.codelab.location.MemoLocation
import com.sap.codelab.location.ReminderRadius

/**
 * Represents a memo.
 */
@Entity(tableName = "memo", indices = [Index(value = ["creationToken"], unique = true)])
internal data class Memo(
        @ColumnInfo(name = "id")
        @PrimaryKey(autoGenerate = true)
        var id: Long,
        @ColumnInfo(name = "title")
        var title: String,
        @ColumnInfo(name = "description")
        var description: String,
        @ColumnInfo(name = "reminderDate")
        var reminderDate: Long,
        @ColumnInfo(name = "reminderLatitude")
        var reminderLatitude: Double?,
        @ColumnInfo(name = "reminderLongitude")
        var reminderLongitude: Double?,
        @ColumnInfo(name = "isDone")
        var isDone: Boolean = false,
        @ColumnInfo(defaultValue = "200")
        val radiusMeters: Int = ReminderRadius.DEFAULT,
        val notifiedAt: Long? = null,
        val creationToken: String? = null
) {
    val location: MemoLocation?
        get() {
            val latitude = reminderLatitude ?: return null
            val longitude = reminderLongitude ?: return null
            return MemoLocation(latitude, longitude).takeIf { it.isValid }
        }

    val isReminderEligible: Boolean
        get() = !isDone && notifiedAt == null && location != null &&
            radiusMeters in ReminderRadius.MIN..ReminderRadius.MAX
}
