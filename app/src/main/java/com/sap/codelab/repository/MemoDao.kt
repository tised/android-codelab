package com.sap.codelab.repository

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow
import com.sap.codelab.model.Memo

/**
 * The Dao representation of a Memo.
 */
@Dao
internal interface MemoDao {

    /**
     * @return all memos that are currently in the database.
     */
    @Query("SELECT * FROM memo ORDER BY id")
    fun getAll(): List<Memo>

    /**
     * @return all memos that are currently in the database and have not yet been marked as "done".
     */
    @Query("SELECT * FROM memo WHERE isDone = 0 ORDER BY id")
    fun getOpen(): List<Memo>

    /**
     * Inserts a new memo. State changes use targeted queries to avoid stale row replacement.
     */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun insert(memo: Memo): Long

    /**
     * @return the memo whose id matches the given id.
     */
    @Query("SELECT * FROM memo WHERE id = :memoId")
    fun getMemoById(memoId: Long): Memo?

    @Query("SELECT id FROM memo WHERE creationToken = :token")
    fun findCreation(token: String): Long?

    @Query("SELECT * FROM memo ORDER BY id")
    fun observeAll(): Flow<List<Memo>>

    @Query("UPDATE memo SET isDone = :isDone WHERE id = :id")
    fun setCompleted(id: Long, isDone: Boolean)

    @Query("UPDATE memo SET notifiedAt = :timestamp WHERE id = :id AND isDone = 0 AND notifiedAt IS NULL")
    fun markNotified(id: Long, timestamp: Long)

    @Query("DELETE FROM memo WHERE id = :id")
    fun delete(id: Long)
}