package com.sap.codelab.repository

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction

@Dao
internal abstract class ReminderBookkeepingDao {
    @Query("SELECT * FROM reminder_bookkeeping WHERE registered = 1")
    abstract fun registrations(): List<ReminderBookkeeping>

    @Query("SELECT id FROM reminder_bookkeeping WHERE posted = 1")
    abstract fun posted(): List<Long>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    protected abstract fun insertIfMissing(row: ReminderBookkeeping)

    @Query("""
        UPDATE reminder_bookkeeping SET registered = 1, latitude = :latitude,
            longitude = :longitude, radiusMeters = :radiusMeters, confirmed = :confirmed
        WHERE id = :id
    """)
    protected abstract fun updateRegistration(
        id: Long, latitude: Double, longitude: Double, radiusMeters: Int, confirmed: Boolean
    )

    @Transaction
    open fun remember(id: Long, latitude: Double, longitude: Double, radiusMeters: Int, confirmed: Boolean) {
        insertIfMissing(ReminderBookkeeping(id))
        updateRegistration(id, latitude, longitude, radiusMeters, confirmed)
    }

    @Query("""
        UPDATE reminder_bookkeeping SET registered = 0, latitude = NULL, longitude = NULL,
            radiusMeters = NULL, confirmed = 0 WHERE id IN (:ids)
    """)
    protected abstract fun clearRegistrations(ids: List<Long>)

    @Query("DELETE FROM reminder_bookkeeping WHERE registered = 0 AND posted = 0")
    protected abstract fun deleteUnused()

    @Transaction
    open fun forget(ids: List<Long>) {
        ids.chunked(900).forEach(::clearRegistrations)
        deleteUnused()
    }

    @Query("UPDATE reminder_bookkeeping SET posted = 1 WHERE id = :id")
    protected abstract fun markPosted(id: Long)

    @Transaction
    open fun rememberPosted(id: Long) {
        insertIfMissing(ReminderBookkeeping(id))
        markPosted(id)
    }

    @Query("UPDATE reminder_bookkeeping SET posted = 0 WHERE id IN (:ids)")
    protected abstract fun clearPosted(ids: List<Long>)

    @Transaction
    open fun forgetPosted(ids: List<Long>) {
        ids.chunked(900).forEach(::clearPosted)
        deleteUnused()
    }
}
