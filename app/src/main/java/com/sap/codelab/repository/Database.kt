package com.sap.codelab.repository

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.sap.codelab.model.Memo

/**
 * That database that is used to store information.
 */
@Database(entities = [Memo::class], version = 3, exportSchema = false)
internal abstract class Database : RoomDatabase() {

    abstract fun getMemoDao(): MemoDao

    companion object {
        val MIGRATION_1_3 = object : Migration(1, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""
                    CREATE TABLE memo_new (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        title TEXT NOT NULL, description TEXT NOT NULL,
                        reminderDate INTEGER NOT NULL,
                        reminderLatitude REAL, reminderLongitude REAL,
                        isDone INTEGER NOT NULL,
                        radiusMeters INTEGER NOT NULL DEFAULT 200, notifiedAt INTEGER, creationToken TEXT)
                """.trimIndent())
                val valid = "NOT (reminderLatitude = 0 AND reminderLongitude = 0) " +
                    "AND reminderLatitude BETWEEN -90 AND 90 AND reminderLongitude BETWEEN -180 AND 180"
                db.execSQL("""
                    INSERT INTO memo_new (id, title, description, reminderDate,
                        reminderLatitude, reminderLongitude, isDone)
                    SELECT id, title, description, reminderDate,
                        CASE WHEN $valid THEN CAST(reminderLatitude AS REAL) ELSE NULL END,
                        CASE WHEN $valid THEN CAST(reminderLongitude AS REAL) ELSE NULL END, isDone
                    FROM memo
                """.trimIndent())
                db.execSQL("DROP TABLE memo")
                db.execSQL("ALTER TABLE memo_new RENAME TO memo")
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("DROP INDEX IF EXISTS index_memo_creationToken")
            }
        }
    }
}