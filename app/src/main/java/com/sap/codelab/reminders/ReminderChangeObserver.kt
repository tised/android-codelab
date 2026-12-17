package com.sap.codelab.reminders

import android.content.Context
import android.database.sqlite.SQLiteException
import android.util.Log
import androidx.work.await
import com.sap.codelab.model.Memo
import com.sap.codelab.repository.IMemoRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.retryWhen

internal class ReminderChangeObserver internal constructor(
    private val changes: Flow<List<Memo>>,
    private val enqueue: suspend () -> Unit
) {
    @Inject
    constructor(repository: IMemoRepository, @ApplicationContext context: Context) : this(
        repository.observeAll(),
        { ReminderReconcileWorker.enqueue(context).await(); Unit }
    )

    suspend fun observe() {
        changes.onEach { enqueue() }.retryWhen { failure, _ ->
            if (failure !is SQLiteException && failure !is IllegalStateException) throw failure
            Log.e("MemoReminders", "Could not observe memo changes or enqueue reconciliation", failure)
            delay(5_000)
            true
        }.collect()
    }
}
