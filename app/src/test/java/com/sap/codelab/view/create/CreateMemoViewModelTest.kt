package com.sap.codelab.view.create

import android.app.Application
import android.database.sqlite.SQLiteException
import androidx.lifecycle.SavedStateHandle
import com.sap.codelab.FakeMemoRepository
import com.sap.codelab.location.MemoLocation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.*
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
class CreateMemoViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private lateinit var repository: FakeMemoRepository
    private lateinit var savedState: SavedStateHandle
    private lateinit var model: CreateMemoViewModel

    @Before fun setup() {
        Dispatchers.setMain(dispatcher)
        repository = FakeMemoRepository()
        savedState = SavedStateHandle()
        model = CreateMemoViewModel(savedState, repository, dispatcher)
        model.title = "Title"
        model.description = "Body"
        model.location = MemoLocation(0.0, 0.0)
    }
    @After fun cleanup() { Dispatchers.resetMain() }

    @Test fun pendingDataIncludesEitherTextOrLocationButNotRadiusAlone() {
        model.title = ""
        model.description = ""
        model.location = null
        model.radius = 500
        assertFalse(model.hasPendingData())
        model.title = " "
        assertTrue(model.hasPendingData())
        model.title = ""
        model.description = "Body"
        assertTrue(model.hasPendingData())
        model.description = ""
        model.location = MemoLocation(0.0, 0.0)
        assertTrue(model.hasPendingData())
        model.location = null
        assertFalse(model.hasPendingData())
    }

    @Test fun invalidInputNeverSaves() = runTest(dispatcher) {
        model.location = null
        model.requestSave(true)
        advanceUntilIdle()
        assertTrue(repository.rows.isEmpty())
        model.location = MemoLocation(0.0, 0.0)
        model.title = " "
        model.requestSave(true)
        advanceUntilIdle()
        assertTrue(repository.rows.isEmpty())
    }

    @Test fun saveWaitsForCommitAndDoubleTapDoesNotInsertTwice() = runTest(dispatcher) {
        model.requestSave(true)
        model.requestSave(true)
        assertEquals(SaveState.SAVING, model.saveState.value)
        assertTrue(repository.rows.isEmpty())
        advanceUntilIdle()
        assertEquals(1, repository.rows.size)
        assertEquals(SaveState.SAVED, model.saveState.value)
    }

    @Test fun deniedPermissionsDoNotSaveUntilSaveAnyway() = runTest(dispatcher) {
        model.requestSave(false)
        assertEquals(SaveState.NEEDS_PERMISSIONS, model.saveState.value)
        assertTrue(repository.rows.isEmpty())
        model.saveMemo()
        advanceUntilIdle()
        assertEquals(1, repository.rows.size)
        assertNull(repository.rows.values.single().notifiedAt)
    }

    @Test fun settingsReturnCanContinueExactlyOnceAndDraftSurvivesRecreation() = runTest(dispatcher) {
        model.radius = 1000
        model.requestSave(false)
        model.awaitPermissions()
        val restored = CreateMemoViewModel(copyState(), repository, dispatcher)
        assertEquals("Title", restored.title)
        assertEquals(MemoLocation(0.0, 0.0), restored.location)
        assertEquals(1000, restored.radius)
        assertEquals(SaveState.AWAITING_EXTERNAL, restored.saveState.value)
        restored.saveMemo()
        restored.saveMemo()
        advanceUntilIdle()
        assertEquals(1, repository.rows.size)
    }

    @Test fun cancellingOrPartiallyGrantingKeepsTheDraftWithoutSaving() = runTest(dispatcher) {
        model.requestSave(false)
        model.awaitPermissions()
        model.permissionsIncomplete()
        assertEquals(SaveState.NEEDS_PERMISSIONS, model.saveState.value)
        model.cancelPermissionSave()
        advanceUntilIdle()
        assertEquals(SaveState.IDLE, model.saveState.value)
        assertEquals("Body", model.description)
        assertTrue(repository.rows.isEmpty())
    }

    @Test fun retryAfterProcessDeathUsesTheSameCreationToken() = runTest(dispatcher) {
        model.requestSave(true)
        val beforeCommit = copyState()
        advanceUntilIdle()
        val restored = CreateMemoViewModel(beforeCommit, repository, dispatcher)
        advanceUntilIdle()
        assertEquals(1, repository.rows.size)
        assertEquals(SaveState.SAVED, restored.saveState.value)
    }

    @Test fun insertFailureIsVisibleAndAllowsRetry() = runTest(dispatcher) {
        repository.beforeSave = { throw SQLiteException("disk full") }
        model.requestSave(true)
        advanceUntilIdle()
        assertEquals(SaveState.ERROR, model.saveState.value)
        assertTrue(repository.rows.isEmpty())
        repository.beforeSave = {}
        model.requestSave(true)
        advanceUntilIdle()
        assertEquals(SaveState.SAVED, model.saveState.value)
    }

    private fun copyState() = SavedStateHandle(savedState.keys().associateWith { savedState.get<Any?>(it) })
}
