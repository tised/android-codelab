package com.sap.codelab.repository

import androidx.room.Room
import android.content.Context
import androidx.annotation.WorkerThread
import com.sap.codelab.model.Memo

private const val DATABASE_NAME: String = "codelab"

/**
 * The repository is used to retrieve data from a data source.
 */
internal object Repository : IMemoRepository {

    private lateinit var database: Database
    var onChanged: () -> Unit = {}

    fun initialize(applicationContext: Context) {
        database = Room.databaseBuilder(applicationContext, Database::class.java, DATABASE_NAME)
            .addMigrations(Database.MIGRATION_1_2).build()
    }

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