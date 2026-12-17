package com.sap.codelab.location

import android.annotation.SuppressLint
import android.content.Context
import android.util.Log
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

internal interface CurrentLocationProvider {
    suspend fun getLastKnownLocation(): MemoLocation?
    suspend fun getCurrentLocation(): MemoLocation?
}

internal class PlayServicesCurrentLocationProvider(context: Context) : CurrentLocationProvider {
    private val client = LocationServices.getFusedLocationProviderClient(context)

    @SuppressLint("MissingPermission")
    override suspend fun getLastKnownLocation(): MemoLocation? = suspendCancellableCoroutine { continuation ->
        client.lastLocation
            .addOnSuccessListener { location ->
                if (continuation.isActive) {
                    continuation.resume(location?.let { MemoLocation(it.latitude, it.longitude) }
                        ?.takeIf { it.isValid })
                }
            }
            .addOnFailureListener {
                Log.w("CurrentLocation", "Could not obtain last known location", it)
                if (continuation.isActive) continuation.resume(null)
            }
    }

    @SuppressLint("MissingPermission")
    override suspend fun getCurrentLocation(): MemoLocation? = suspendCancellableCoroutine { continuation ->
        val token = CancellationTokenSource()
        continuation.invokeOnCancellation { token.cancel() }
        client.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, token.token)
            .addOnSuccessListener { location ->
                if (continuation.isActive) {
                    continuation.resume(location?.let { MemoLocation(it.latitude, it.longitude) }
                        ?.takeIf { it.isValid })
                }
            }
            .addOnFailureListener {
                Log.w("CurrentLocation", "Could not obtain current location", it)
                if (continuation.isActive) continuation.resume(null)
            }
    }
}
