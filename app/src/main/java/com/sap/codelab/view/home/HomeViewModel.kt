package com.sap.codelab.view.home

import android.database.sqlite.SQLiteException
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sap.codelab.model.Memo
import com.sap.codelab.R
import com.sap.codelab.repository.Repository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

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

internal class HomeViewModel : ViewModel() {
    private val showAll = MutableStateFlow(false)
    val error = MutableStateFlow(false)
    val allMemos = Repository.observeAll().catch { failure ->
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
        if (!isChecked) return
        viewModelScope.launch(Dispatchers.IO) {
            try {
                Repository.complete(memo.id)
            } catch (failure: SQLiteException) {
                Log.e("Home", "Could not complete memo", failure)
                error.value = true
            }
        }
    }
}
