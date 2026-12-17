package com.sap.codelab.repository

import androidx.annotation.WorkerThread
import com.sap.codelab.model.Memo

/**
 * The repository is used to retrieve data from a data source.
 */
internal class Repository(
    private val database: Database,
    private val onChanged: () -> Unit
) : IMemoRepository {

    @WorkerThread
    @Synchronized
    override fun saveMemo(memo: Memo): Long {
        memo.creationToken?.let { token ->
            database.getMemoDao().findCreation(token)?.let { return it }
        }
        val id = database.getMemoDao().insert(memo)
        onChanged()
        return id
    }

    @WorkerThread
    override fun getOpen(): List<Memo> = database.getMemoDao().getOpen()

    @WorkerThread
    override fun getAll(): List<Memo> = database.getMemoDao().getAll()

    @WorkerThread
    override fun getMemoById(id: Long): Memo? = database.getMemoDao().getMemoById(id)

    override fun observeAll() = database.getMemoDao().observeAll()

    @Synchronized
    override fun setCompleted(id: Long, isDone: Boolean) {
        database.getMemoDao().setCompleted(id, isDone)
        onChanged()
    }

    @Synchronized
    override fun markNotified(id: Long, timestamp: Long) {
        database.getMemoDao().markNotified(id, timestamp)
        onChanged()
    }

    @Synchronized
    override fun delete(id: Long) {
        database.getMemoDao().delete(id)
        onChanged()
    }
}