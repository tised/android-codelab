package com.sap.codelab.view.home

import android.database.sqlite.SQLiteException
import android.app.Application
import com.sap.codelab.FakeMemoRepository
import com.sap.codelab.testMemo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [33])
class HomeViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private lateinit var repository: FakeMemoRepository
    private lateinit var model: HomeViewModel

    @Before fun setup() {
        Dispatchers.setMain(dispatcher)
        repository = FakeMemoRepository(listOf(testMemo().copy(notifiedAt = 123)))
        model = HomeViewModel(repository, dispatcher)
    }

    @After fun cleanup() { Dispatchers.resetMain() }

    @Test fun completionCanBeReversedAndPreservesMemoData() = runTest(dispatcher) {
        val original = requireNotNull(repository.getMemoById(1))
        model.updateMemo(original, true)
        advanceUntilIdle()
        assertEquals(original.copy(isDone = true), repository.getMemoById(1))
        model.updateMemo(original, false)
        advanceUntilIdle()
        assertEquals(original, repository.getMemoById(1))
    }

    @Test fun rapidChangesAreAppliedInOrder() = runTest(dispatcher) {
        val memo = requireNotNull(repository.getMemoById(1))
        model.updateMemo(memo, true)
        model.updateMemo(memo, false)
        model.updateMemo(memo, true)
        advanceUntilIdle()
        assertTrue(requireNotNull(repository.getMemoById(1)).isDone)
    }

    @Test fun failedUpdateReportsErrorAndLeavesMemoUnchanged() = runTest(dispatcher) {
        val memo = requireNotNull(repository.getMemoById(1))
        repository.beforeSetCompleted = { throw SQLiteException("update failed") }
        model.updateMemo(memo, true)
        advanceUntilIdle()
        assertTrue(model.error.value)
        assertEquals(memo, repository.getMemoById(1))
    }
}
