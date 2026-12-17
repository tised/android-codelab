package com.sap.codelab.reminders

import android.content.Context
import android.util.Log
import androidx.work.BackoffPolicy
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import androidx.hilt.work.HiltWorker
import com.sap.codelab.R
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException

@HiltWorker
internal class ReminderReconcileWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted parameters: WorkerParameters,
    private val reminders: GeolocationNotificationManager,
    private val reminderStatus: ReminderStatus
) :
    CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        Log.d("MemoReminders", "doWork: force=${inputData.getBoolean("force", false)} entered=${inputData.getLongArray("entered")?.joinToString()}")
        return try {
            reminderStatus.flow.value = reminders.reconcile(
                force = inputData.getBoolean("force", false),
                enteredIds = inputData.getLongArray("entered")?.toList().orEmpty()
            )
            Result.success()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: GeofenceFailure) {
            Log.e("MemoReminders", "Geofence reconciliation failed", failure)
            reminderStatus.flow.value = R.string.reminders_registration_error
            if (failure.retryable && runAttemptCount < 5) Result.retry() else Result.failure()
        } catch (failure: IOException) {
            Log.e("MemoReminders", "Reminder bookkeeping failed", failure)
            reminderStatus.flow.value = R.string.reminders_registration_error
            if (runAttemptCount < 5) Result.retry() else Result.failure()
        } catch (failure: android.database.sqlite.SQLiteException) {
            Log.e("MemoReminders", "Reminder database operation failed", failure)
            reminderStatus.flow.value = R.string.reminders_registration_error
            if (runAttemptCount < 5) Result.retry() else Result.failure()
        } catch (failure: SecurityException) {
            Log.e("MemoReminders", "Reminder permission revoked during processing", failure)
            reminderStatus.flow.value = R.string.reminders_precise_permission
            Result.success()
        }
    }
    companion object {
        fun enqueue(context: Context, force: Boolean = false, entered: LongArray = longArrayOf()) =
            WorkManager.getInstance(context).enqueueUniqueWork(
                "memo-reminder-reconciliation", ExistingWorkPolicy.APPEND_OR_REPLACE,
                OneTimeWorkRequestBuilder<ReminderReconcileWorker>()
                    .setInputData(workDataOf("force" to force, "entered" to entered))
                    .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.SECONDS).build()
            )
    }
}
