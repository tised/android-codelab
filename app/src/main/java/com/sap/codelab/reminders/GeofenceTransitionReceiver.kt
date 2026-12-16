package com.sap.codelab.reminders

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.google.android.gms.location.Geofence
import com.google.android.gms.location.GeofenceStatusCodes
import com.google.android.gms.location.GeofencingEvent
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executor

internal class GeofenceTransitionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val event = GeofencingEvent.fromIntent(intent)
        if (event == null) {
            Log.e("MemoReminders", "Missing geofence event")
            return
        }
        if (event.hasError()) {
            Log.e("MemoReminders", "Geofence provider error: ${event.errorCode}")
            if (event.errorCode == GeofenceStatusCodes.GEOFENCE_NOT_AVAILABLE) {
                finishAfterEnqueue(context, force = true)
            }
            return
        }
        if (event.geofenceTransition != Geofence.GEOFENCE_TRANSITION_ENTER) return
        val ids = event.triggeringGeofences.orEmpty().mapNotNull {
            it.requestId.toLongOrNull().also { id ->
                if (id == null) Log.e("MemoReminders", "Invalid geofence request ID")
            }
        }.distinct().toLongArray()
        if (ids.isNotEmpty()) finishAfterEnqueue(context, entered = ids)
    }

    private fun finishAfterEnqueue(context: Context, force: Boolean = false, entered: LongArray = longArrayOf()) {
        val result = goAsync()
        val operation = ReminderWork.enqueue(context, force, entered)
        operation.result.addListener({
            try {
                operation.result.get()
            } catch (failure: ExecutionException) {
                Log.e("MemoReminders", "Could not persist geofence event", failure)
            } catch (failure: InterruptedException) {
                Thread.currentThread().interrupt()
                Log.e("MemoReminders", "Geofence enqueue interrupted", failure)
            } finally {
                result.finish()
            }
        }, Executor { it.run() })
    }
}
