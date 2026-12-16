package com.sap.codelab.view.detail

import android.database.sqlite.SQLiteException
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sap.codelab.model.Memo
import com.sap.codelab.repository.Repository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers

internal class ViewMemoViewModel : ViewModel() {
    private val _memos = MutableStateFlow<List<Memo>?>(null)
    val memos: StateFlow<List<Memo>?> = _memos
    val loadError = MutableStateFlow(false)
    val deleteState = MutableStateFlow(DeleteState.IDLE)

    init {
        viewModelScope.launch {
            Repository.observeAll().catch { failure ->
                if (failure !is SQLiteException) throw failure
                Log.e("ViewMemo", "Could not load memo", failure)
                loadError.value = true
            }.collect { _memos.value = it }
        }
    }

    fun delete(id: Long) {
        if (deleteState.value == DeleteState.DELETING || deleteState.value == DeleteState.DELETED) return
        deleteState.value = DeleteState.DELETING
        viewModelScope.launch(Dispatchers.IO) {
            try {
                Repository.delete(id)
                deleteState.value = DeleteState.DELETED
            } catch (failure: SQLiteException) {
                Log.e("ViewMemo", "Could not delete memo", failure)
                deleteState.value = DeleteState.ERROR
            }
        }
    }
}

internal enum class DeleteState { IDLE, DELETING, DELETED, ERROR }
