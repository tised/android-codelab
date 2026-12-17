package com.sap.codelab

import com.sap.codelab.model.Memo
import com.sap.codelab.repository.IMemoRepository
import kotlinx.coroutines.flow.MutableStateFlow

internal class FakeMemoRepository(initial: List<Memo> = emptyList()) : IMemoRepository {
    val rows = initial.associateBy { it.id }.toMutableMap()
    private val flow = MutableStateFlow(initial)
    var beforeSave: () -> Unit = {}
    var beforeSetCompleted: () -> Unit = {}

    override fun saveMemo(memo: Memo): Long {
        beforeSave()
        memo.creationToken?.let { token ->
            rows.values.find { it.creationToken == token }?.let { return it.id }
        }
        val id = if (memo.id != 0L) memo.id else (rows.keys.maxOrNull() ?: 0) + 1
        rows[id] = memo.copy(id = id)
        emit()
        return id
    }
    override fun getAll() = rows.values.sortedBy { it.id }
    override fun getOpen() = getAll().filterNot { it.isDone }
    override fun getMemoById(id: Long) = rows[id]
    override fun observeAll() = flow
    override fun setCompleted(id: Long, isDone: Boolean) {
        beforeSetCompleted()
        rows[id]?.let { rows[id] = it.copy(isDone = isDone) }
        emit()
    }
    override fun markNotified(id: Long, timestamp: Long) {
        rows[id]?.takeIf { !it.isDone && it.notifiedAt == null }?.let { rows[id] = it.copy(notifiedAt = timestamp) }
        emit()
    }
    override fun delete(id: Long) { rows.remove(id); emit() }
    private fun emit() { flow.value = getAll() }
}

internal fun testMemo(id: Long = 1) = Memo(id, "Memo $id", "Note $id", 0, 52.520008, 13.404954)
