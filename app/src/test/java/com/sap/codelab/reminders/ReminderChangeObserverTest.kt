package com.sap.codelab.reminders

import android.app.Application
import android.database.sqlite.SQLiteException
import androidx.room.Room
import com.sap.codelab.FakeMemoRepository
import com.sap.codelab.model.Memo
import com.sap.codelab.repository.Database
import com.sap.codelab.repository.Repository
import com.sap.codelab.testMemo
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [33])
class ReminderChangeObserverTest {
    @Test fun roomWritesScheduleReconciliation() = runBlocking {
        val database = Room.inMemoryDatabaseBuilder(
            RuntimeEnvironment.getApplication(), Database::class.java
        ).allowMainThreadQueries().build()
        try {
            val repository = Repository(database)
            val scheduled = Channel<Unit>(Channel.UNLIMITED)
            val observer = ReminderChangeObserver(repository.observeAll()) { scheduled.send(Unit) }
            val job = launch { observer.observe() }
            try {
                withTimeout(10_000) {
                    scheduled.receive()
                    val id = repository.saveMemo(testMemo().copy(id = 0))
                    scheduled.receive()
                    repository.markNotified(id, 123)
                    scheduled.receive()
                    repository.setCompleted(id, true)
                    scheduled.receive()
                    repository.delete(id)
                    scheduled.receive()
                }
            } finally {
                job.cancelAndJoin()
            }
        } finally {
            database.close()
        }
    }

    @Test fun failedEnqueueIsRetriedWithLatestState() = runTest {
        val repository = FakeMemoRepository()
        var attempts = 0
        val scheduledSizes = mutableListOf<Int>()
        val observer = ReminderChangeObserver(repository.observeAll()) {
            attempts++
            if (attempts == 1) throw SQLiteException("enqueue failed")
            scheduledSizes += repository.getAll().size
        }
        backgroundScope.launch { observer.observe() }
        runCurrent()
        assertEquals(1, attempts)
        repository.saveMemo(testMemo())
        advanceTimeBy(5_000)
        runCurrent()
        assertEquals(2, attempts)
        assertEquals(listOf(1), scheduledSizes)
        repository.delete(1)
        runCurrent()
        assertEquals(listOf(1, 0), scheduledSizes)
    }

    @Test fun failedDatabaseObservationIsRetried() = runTest {
        var subscriptions = 0
        var scheduled = 0
        val changes = flow<List<Memo>> {
            subscriptions++
            if (subscriptions == 1) throw SQLiteException("query failed")
            emit(emptyList())
        }
        backgroundScope.launch { ReminderChangeObserver(changes) { scheduled++ }.observe() }
        runCurrent()
        assertEquals(1, subscriptions)
        assertEquals(0, scheduled)
        advanceTimeBy(5_000)
        runCurrent()
        assertEquals(2, subscriptions)
        assertEquals(1, scheduled)
    }

    @Test fun rapidChangesScheduleTheLatestState() = runTest {
        val repository = FakeMemoRepository()
        val scheduledSizes = mutableListOf<Int>()
        backgroundScope.launch {
            ReminderChangeObserver(repository.observeAll()) {
                scheduledSizes += repository.getAll().size
            }.observe()
        }
        runCurrent()
        repository.saveMemo(testMemo(1))
        repository.saveMemo(testMemo(2))
        repository.delete(1)
        runCurrent()
        assertEquals(listOf(0, 1), scheduledSizes)
    }
}
