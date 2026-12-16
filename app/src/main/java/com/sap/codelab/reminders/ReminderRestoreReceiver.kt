package com.sap.codelab.reminders

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executor

internal class ReminderRestoreReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED &&
            intent.action != Intent.ACTION_MY_PACKAGE_REPLACED &&
            intent.action != android.location.LocationManager.PROVIDERS_CHANGED_ACTION) return
        val pending = goAsync()
        val operation = ReminderWork.enqueue(context, force = true)
        operation.result.addListener({
            try {
                operation.result.get()
            } catch (failure: ExecutionException) {
                Log.e("MemoReminders", "Could not persist reminder restoration", failure)
            } catch (failure: InterruptedException) {
                Thread.currentThread().interrupt()
                Log.e("MemoReminders", "Reminder restoration interrupted", failure)
            } finally {
                pending.finish()
            }
        }, Executor { it.run() })
    }
}
