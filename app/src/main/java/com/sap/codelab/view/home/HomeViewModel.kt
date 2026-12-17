package com.sap.codelab.view.home

import android.database.sqlite.SQLiteException
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sap.codelab.model.Memo
import com.sap.codelab.R
import com.sap.codelab.repository.Repository
import com.sap.codelab.repository.IMemoRepository
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

internal fun reminderWarning(
    hasEligibleMemos: Boolean,
    hasPreciseLocation: Boolean,
    locationPermissionMissing: Boolean,
    status: Int?
): Int? {
    if (!hasEligibleMemos) return null
    return when {
        !hasPreciseLocation -> R.string.reminders_precise_permission
        locationPermissionMissing -> R.string.reminders_background_permission
        status == R.string.reminders_precise_permission ||
            status == R.string.reminders_background_permission -> null
        else -> status
    }
}

internal class HomeViewModel @JvmOverloads constructor(
    private val repository: IMemoRepository = Repository,
    private val io: CoroutineDispatcher = Dispatchers.IO
) : ViewModel() {
    private val showAll = MutableStateFlow(false)
    private val completionUpdates = Mutex()
    val error = MutableStateFlow(false)
    val allMemos = repository.observeAll().catch { failure ->
        if (failure !is SQLiteException) throw failure
        Log.e("Home", "Could not load memos", failure)
        error.value = true
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val memos: StateFlow<List<Memo>> = combine(allMemos, showAll) { memos, all ->
        if (all) memos else memos.filterNot { it.isDone }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun loadAllMemos() { showAll.value = true }
    fun loadOpenMemos() { showAll.value = false }

    fun updateMemo(memo: Memo, isChecked: Boolean) {
        viewModelScope.launch {
            try {
                completionUpdates.withLock {
                    withContext(io) { repository.setCompleted(memo.id, isChecked) }
                }
            } catch (failure: SQLiteException) {
                Log.e("Home", "Could not update memo completion", failure)
                error.value = true
            }
        }
    }
}
