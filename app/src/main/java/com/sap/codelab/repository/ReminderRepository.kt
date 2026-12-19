package com.sap.codelab.repository

import com.sap.codelab.reminders.ReminderRegion

internal class ReminderRepository(private val database: Database) {
    private val dao get() = database.getReminderBookkeepingDao()

    fun registrations(): Map<Long, ReminderBookkeeping> = dao.registrations().associateBy { it.id }

    fun remember(region: ReminderRegion, confirmed: Boolean) =
        dao.remember(region.id, region.location.latitude, region.location.longitude, region.radiusMeters, confirmed)

    fun forget(ids: List<Long>) = dao.forget(ids)

    fun posted(): Set<Long> = dao.posted().toSet()

    fun rememberPosted(id: Long) = dao.rememberPosted(id)

    fun forgetPosted(ids: Set<Long>) = dao.forgetPosted(ids.toList())
}
