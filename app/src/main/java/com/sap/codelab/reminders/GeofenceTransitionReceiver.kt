package com.sap.codelab.reminders

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.work.await
import com.google.android.gms.location.Geofence
import com.google.android.gms.location.GeofenceStatusCodes
import com.google.android.gms.location.GeofencingEvent
import com.sap.codelab.utils.coroutines.ScopeProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout

internal class GeofenceTransitionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED ||
            intent.action == Intent.ACTION_MY_PACKAGE_REPLACED ||
            intent.action == android.location.LocationManager.PROVIDERS_CHANGED_ACTION) {
            finishAfterEnqueue(context, force = true)
            return
        }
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
        ScopeProvider.application.launch(Dispatchers.IO) {
            try {
                withTimeout(8_000) {
                    ReminderReconcileWorker.enqueue(context, force, entered).await()
                }
            } catch (failure: TimeoutCancellationException) {
                Log.e("MemoReminders", "Timed out persisting geofence event", failure)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: android.database.sqlite.SQLiteException) {
                Log.e("MemoReminders", "Could not persist geofence event", failure)
            } catch (failure: IllegalStateException) {
                Log.e("MemoReminders", "Could not enqueue geofence event", failure)
            } finally {
                result.finish()
            }
        }
    }
}
