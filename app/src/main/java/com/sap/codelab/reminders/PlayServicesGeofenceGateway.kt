package com.sap.codelab.reminders

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.location.Geofence
import com.google.android.gms.location.GeofenceStatusCodes
import com.google.android.gms.location.GeofencingRequest
import com.google.android.gms.location.LocationServices
import com.google.android.gms.tasks.Task
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

internal class PlayServicesGeofenceGateway(context: Context) : GeofenceGateway {
    private val client = LocationServices.getGeofencingClient(context)
    private val intent = PendingIntent.getBroadcast(
        context, 0,
        Intent(context, GeofenceTransitionReceiver::class.java),
        PendingIntent.FLAG_UPDATE_CURRENT or
            if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
    )

    @SuppressLint("MissingPermission")
    override suspend fun add(regions: List<ReminderRegion>) {
        if (regions.isEmpty()) return
        val request = GeofencingRequest.Builder()
            .setInitialTrigger(GeofencingRequest.INITIAL_TRIGGER_ENTER)
            .addGeofences(regions.map {
                Geofence.Builder().setRequestId(it.id.toString())
                    .setCircularRegion(it.location.latitude, it.location.longitude, it.radiusMeters.toFloat())
                    .setExpirationDuration(Geofence.NEVER_EXPIRE)
                    .setTransitionTypes(Geofence.GEOFENCE_TRANSITION_ENTER).build()
            }).build()
        client.addGeofences(request, intent).awaitResult()
    }

    override suspend fun remove(ids: List<Long>) {
        if (ids.isNotEmpty()) client.removeGeofences(ids.map(Long::toString)).awaitResult()
    }
}

private suspend fun Task<Void>.awaitResult(): Unit = suspendCancellableCoroutine { continuation ->
    addOnSuccessListener { if (continuation.isActive) continuation.resume(Unit) }
    addOnFailureListener {
        val retryable = it !is SecurityException &&
            (it !is ApiException || it.statusCode != GeofenceStatusCodes.GEOFENCE_TOO_MANY_GEOFENCES)
        if (continuation.isActive) continuation.resumeWithException(GeofenceFailure(retryable, it))
    }
}
