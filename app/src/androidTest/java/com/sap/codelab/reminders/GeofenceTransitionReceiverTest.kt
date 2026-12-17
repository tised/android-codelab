package com.sap.codelab.reminders

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.WorkManager
import com.google.android.gms.location.GeofenceStatusCodes
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class GeofenceTransitionReceiverTest {
    @Test fun consecutiveProviderErrorsFinishAndEnqueueRecovery() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val workManager = WorkManager.getInstance(context)
        val workName = "memo-reminder-reconciliation"

        repeat(2) {
            val previous = workManager.getWorkInfosForUniqueWork(workName).get(10, TimeUnit.SECONDS)
                .map { it.id }.toSet()
            val finished = CountDownLatch(1)
            val intent = Intent(context, GeofenceTransitionReceiver::class.java)
                .putExtra("gms_error_code", GeofenceStatusCodes.GEOFENCE_NOT_AVAILABLE)
            context.sendOrderedBroadcast(intent, null, object : BroadcastReceiver() {
                override fun onReceive(context: Context, intent: Intent) {
                    finished.countDown()
                }
            }, Handler(Looper.getMainLooper()), Activity.RESULT_OK, null, null)

            assertTrue("Receiver did not finish its broadcast", finished.await(10, TimeUnit.SECONDS))
            val current = workManager.getWorkInfosForUniqueWork(workName).get(10, TimeUnit.SECONDS)
            assertTrue("Receiver did not enqueue recovery", current.any { it.id !in previous })
        }
    }
}
