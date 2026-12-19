package com.sap.codelab.repository

import android.content.Context
import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.sap.codelab.model.Memo

/**
 * That database that is used to store information.
 */
@Database(entities = [Memo::class, ReminderBookkeeping::class], version = 3, exportSchema = false)
internal abstract class Database : RoomDatabase() {

    abstract fun getMemoDao(): MemoDao
    abstract fun getReminderBookkeepingDao(): ReminderBookkeepingDao

    companion object {
        val MIGRATION_1_2 = object : Migration(1, 2) {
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

        fun migration2To3(context: Context) = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS reminder_bookkeeping (
                        id INTEGER NOT NULL PRIMARY KEY, registered INTEGER NOT NULL,
                        latitude REAL, longitude REAL, radiusMeters INTEGER,
                        confirmed INTEGER NOT NULL, posted INTEGER NOT NULL)
                """.trimIndent())

                val preferences = context.getSharedPreferences("geofence_registrations", Context.MODE_PRIVATE)
                preferences.all.forEach { (key, value) ->
                    val id = key.removePrefix("region:").toLongOrNull() ?: return@forEach
                    val signature = value.toString()
                    val raw = signature.removePrefix("pending:")
                    val parts = raw.split(',')
                    val latitude = parts.getOrNull(0)?.toDoubleOrNull()
                    val longitude = parts.getOrNull(1)?.toDoubleOrNull()
                    val radius = parts.getOrNull(2)?.toIntOrNull()
                    val confirmed = !signature.startsWith("pending:") && parts.size == 3 &&
                        latitude != null && longitude != null && radius != null &&
                        "$latitude,$longitude,$radius" == raw
                    db.execSQL(
                        "INSERT OR REPLACE INTO reminder_bookkeeping VALUES (?, 1, ?, ?, ?, ?, 0)",
                        arrayOf(id, latitude, longitude, radius, if (confirmed) 1 else 0)
                    )
                }
                preferences.getStringSet("posted", emptySet()).orEmpty()
                    .mapNotNull(String::toLongOrNull).forEach { id ->
                        db.execSQL(
                            "INSERT OR IGNORE INTO reminder_bookkeeping " +
                                "(id, registered, confirmed, posted) VALUES (?, 0, 0, 0)",
                            arrayOf(id)
                        )
                        db.execSQL("UPDATE reminder_bookkeeping SET posted = 1 WHERE id = ?", arrayOf(id))
                    }
            }
        }
    }
}