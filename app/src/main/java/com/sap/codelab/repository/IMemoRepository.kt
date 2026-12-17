package com.sap.codelab.repository

import com.sap.codelab.model.Memo
import kotlinx.coroutines.flow.Flow

/**
 * Interface for a repository offering memo related CRUD operations.
 */
internal interface IMemoRepository {

    /**
     * Saves the given memo to the database.
     */
    fun saveMemo(memo: Memo): Long

    /**
     * @return all memos currently in the database.
     */
    fun getAll(): List<Memo>

    /**
     * @return all memos currently in the database, except those that have been marked as "done".
     */
    fun getOpen(): List<Memo>

    /**
     * @return the memo whose id matches the given id.
     */
    fun getMemoById(id: Long): Memo?

    fun observeAll(): Flow<List<Memo>>
    fun setCompleted(id: Long, isDone: Boolean)
    fun markNotified(id: Long, timestamp: Long)
    fun delete(id: Long)
}