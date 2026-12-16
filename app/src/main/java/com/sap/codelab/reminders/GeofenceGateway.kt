package com.sap.codelab.reminders

import com.sap.codelab.location.MemoLocation

internal data class ReminderRegion(val id: Long, val location: MemoLocation, val radiusMeters: Int)

internal class GeofenceFailure(val retryable: Boolean, cause: Exception) : Exception(cause)

internal interface GeofenceGateway {
    suspend fun add(regions: List<ReminderRegion>)
    suspend fun remove(ids: List<Long>)
}
