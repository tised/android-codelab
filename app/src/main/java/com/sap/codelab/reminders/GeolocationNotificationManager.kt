package com.sap.codelab.reminders

import android.util.Log
import com.sap.codelab.model.Memo
import com.sap.codelab.repository.IMemoRepository
import com.sap.codelab.repository.ReminderRepository
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal const val MAX_ACTIVE_REMINDERS = 100

internal fun reminderCandidates(memos: List<Memo>): List<Memo> =
    memos.filter(Memo::isReminderEligible).sortedBy(Memo::id)

internal class GeolocationNotificationManager(
    private val repository: IMemoRepository,
    private val gateway: GeofenceGateway,
    private val notifications: ReminderNotifications,
    private val store: ReminderRepository,
    private val missingCapability: () -> Int?
) {
    private val mutex = Mutex()

    suspend fun reconcile(force: Boolean = false, enteredIds: List<Long> = emptyList()): Int? =
        mutex.withLock {
            val missing = missingCapability()
            if (missing == null) {
                enteredIds.distinct().forEach { id ->
                    // Serialize the notification side effect with completion/deletion row mutations.
                    synchronized(repository) {
                        val memo = repository.getMemoById(id)
                        if (memo?.isReminderEligible == true) {
                            store.rememberPosted(id)
                            if (notifications.post(memo) && memo.notifiedAt == null) {
                                repository.markNotified(id, System.currentTimeMillis())
                            }
                        }
                    }
                }
            }
            val all = repository.getAll()
            val retainedNotifications = all.filter { !it.isDone }.map { it.id }.toSet()
            val removedNotifications = store.posted() - retainedNotifications
            removedNotifications.forEach(notifications::cancel)
            store.forgetPosted(removedNotifications)

            val desired = if (missing == null) reminderCandidates(all).take(MAX_ACTIVE_REMINDERS)
                .map { ReminderRegion(it.id, requireNotNull(it.location), it.radiusMeters) } else emptyList()
            val known = store.registrations()
            val desiredIds = desired.map { it.id }.toSet()
            val obsolete = (known.keys - desiredIds).toList()
            gateway.remove(obsolete)
            store.forget(obsolete)
            val additions = desired.filter {
                force || known[it.id]?.matches(it) != true
            }
            // A process can die between the provider call and its acknowledgement.
            // Persist attempted IDs first so a later reconcile can also remove uncertain registrations.
            additions.forEach { store.remember(it, confirmed = false) }
            Log.d("MemoReminders", "reconcile: $additions")
            gateway.add(additions)
            additions.forEach { store.remember(it, confirmed = true) }
            missing
        }
}
