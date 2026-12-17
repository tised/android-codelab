package com.sap.codelab.view

import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.sap.codelab.reminders.ReminderReconcileWorker
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DependencyGraphTest {
    @Test fun applicationGraphSharesDependenciesAndCreatesWorker() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val first = testDependencies(context)
        val second = testDependencies(context)
        assertSame(first.repository, second.repository)
        assertSame(first.capabilities, second.capabilities)
        assertSame(first.reminderStatus, second.reminderStatus)

        val workManager = WorkManager.getInstance(context)
        val request = OneTimeWorkRequestBuilder<ReminderReconcileWorker>().build()
        workManager.enqueue(request).result.get(10, TimeUnit.SECONDS)
        val deadline = SystemClock.elapsedRealtime() + 30_000
        var state = requireNotNull(workManager.getWorkInfoById(request.id).get(10, TimeUnit.SECONDS)).state
        while (!state.isFinished && SystemClock.elapsedRealtime() < deadline) {
            SystemClock.sleep(100)
            state = requireNotNull(workManager.getWorkInfoById(request.id).get(10, TimeUnit.SECONDS)).state
        }
        assertTrue("Worker did not finish: $state", state.isFinished)
        assertEquals(WorkInfo.State.SUCCEEDED, state)
    }
}
