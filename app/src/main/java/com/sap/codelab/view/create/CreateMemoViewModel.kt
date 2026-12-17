package com.sap.codelab.view.create

import android.database.sqlite.SQLiteException
import android.util.Log
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sap.codelab.location.MemoLocation
import com.sap.codelab.location.ReminderRadius
import com.sap.codelab.model.Memo
import com.sap.codelab.repository.IMemoRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import java.util.UUID
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal enum class SaveState { IDLE, NEEDS_PERMISSIONS, AWAITING_EXTERNAL, SAVING, SAVED, ERROR }

@HiltViewModel
internal class CreateMemoViewModel @Inject constructor(
    private val state: SavedStateHandle,
    private val repository: IMemoRepository,
    private val io: CoroutineDispatcher
) : ViewModel() {
    val saveState: StateFlow<SaveState> = state.getStateFlow("saveState", SaveState.IDLE)
    var title: String
        get() = state["title"] ?: ""
        set(value) { state["title"] = value }
    var description: String
        get() = state["description"] ?: ""
        set(value) { state["description"] = value }
    var radius: Int
        get() = state["radius"] ?: ReminderRadius.DEFAULT
        set(value) {
            require(value in ReminderRadius.MIN..ReminderRadius.MAX)
            state["radius"] = value
        }
    var location: MemoLocation?
        get() {
            val latitude = state.get<Double>("latitude") ?: return null
            val longitude = state.get<Double>("longitude") ?: return null
            return MemoLocation(latitude, longitude).takeIf { it.isValid }
        }
        set(value) {
            state["latitude"] = value?.latitude
            state["longitude"] = value?.longitude
        }
    private val token: String = state.get<String>("creationToken") ?: UUID.randomUUID().toString().also {
        state["creationToken"] = it
    }

    init {
        if (saveState.value == SaveState.SAVING) {
            state["saveState"] = SaveState.IDLE
            saveMemo()
        }
    }

    fun isMemoValid() = title.isNotBlank() && description.isNotBlank() && location != null &&
        radius in ReminderRadius.MIN..ReminderRadius.MAX

    fun hasPendingData() = title.isNotEmpty() || description.isNotEmpty() || location != null

    fun requestSave(capabilitiesReady: Boolean) {
        if (saveState.value == SaveState.SAVING || saveState.value == SaveState.SAVED || !isMemoValid()) return
        if (capabilitiesReady) saveMemo() else state["saveState"] = SaveState.NEEDS_PERMISSIONS
    }

    fun awaitPermissions() { state["saveState"] = SaveState.AWAITING_EXTERNAL }
    fun permissionsIncomplete() { state["saveState"] = SaveState.NEEDS_PERMISSIONS }
    fun cancelPermissionSave() { state["saveState"] = SaveState.IDLE }

    fun saveMemo() {
        if (saveState.value == SaveState.SAVING || saveState.value == SaveState.SAVED || !isMemoValid()) return
        val point = requireNotNull(location)
        val memo = Memo(0, title, description, 0, point.latitude, point.longitude,
            radiusMeters = radius, creationToken = token)
        state["saveState"] = SaveState.SAVING
        viewModelScope.launch {
            try {
                withContext(io) { repository.saveMemo(memo) }
                state["saveState"] = SaveState.SAVED
            } catch (failure: SQLiteException) {
                Log.e("CreateMemo", "Could not save memo", failure)
                state["saveState"] = SaveState.ERROR
            }
        }
    }
}
