package com.sap.codelab.repository

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.sap.codelab.location.MemoLocation
import com.sap.codelab.reminders.ReminderRegion
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [33])
class ReminderBookkeepingMigrationTest {
    private val context: Context get() = RuntimeEnvironment.getApplication()
    private val preferences get() = context.getSharedPreferences("geofence_registrations", Context.MODE_PRIVATE)

    @Before fun setup() {
        context.deleteDatabase(DATABASE_NAME)
        preferences.edit().clear().commit()
    }

    @After fun cleanup() {
        context.deleteDatabase(DATABASE_NAME)
        preferences.edit().clear().commit()
    }

    @Test fun upgradePreservesRegistrationsAndPostedIdsOnlyOnce() {
        preferences.edit()
            .putString("region:1", "52.5,13.4,200")
            .putString("region:2", "pending:0.0,0.0,10")
            .putString("region:3", "invalid")
            .putString("region:bad", "ignored")
            .putStringSet("posted", setOf("1", "4", "invalid"))
            .commit()
        createVersion2Database()

        val firstDatabase = openDatabase()
        try {
            val database = firstDatabase
            val store = ReminderRepository(database)
            assertEquals(3, database.openHelper.writableDatabase.version)
            assertEquals(setOf(1L, 2L, 3L), store.registrations().keys)
            assertTrue(store.registrations().getValue(1).matches(region(1, 52.5, 13.4, 200)))
            assertFalse(store.registrations().getValue(2).confirmed)
            assertFalse(store.registrations().getValue(3).confirmed)
            assertEquals(setOf(1L, 4L), store.posted())
            store.forget(listOf(1))
            store.forgetPosted(setOf(4))
        } finally {
            firstDatabase.close()
        }

        val reopenedDatabase = openDatabase()
        try {
            val database = reopenedDatabase
            val store = ReminderRepository(database)
            assertEquals(setOf(2L, 3L), store.registrations().keys)
            assertEquals(setOf(1L), store.posted())
            store.remember(region(1, 1.0, 2.0, 10), confirmed = true)
            store.forgetPosted(setOf(1))
            assertTrue(store.registrations().getValue(1).matches(region(1, 1.0, 2.0, 10)))
            assertTrue(store.posted().isEmpty())
        } finally {
            reopenedDatabase.close()
        }
    }

    @Test fun interruptedUpgradeRollsBackAndCanBeRetried() {
        preferences.edit().putString("region:1", "52.5,13.4,200").commit()
        createVersion2Database()
        val migration = Database.migration2To3(context)
        val failedDatabase = Room.databaseBuilder(context, Database::class.java, DATABASE_NAME)
            .addMigrations(object : Migration(2, 3) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    migration.migrate(db)
                    throw IllegalStateException("Simulated interruption")
                }
            }).allowMainThreadQueries().build()
        try {
            try {
                failedDatabase.openHelper.writableDatabase
                fail("Expected migration failure")
            } catch (expected: IllegalStateException) {
                assertEquals("Simulated interruption", expected.message)
            }
        } finally {
            failedDatabase.close()
        }

        val database = openDatabase()
        try {
            assertTrue(ReminderRepository(database).registrations().getValue(1)
                .matches(region(1, 52.5, 13.4, 200)))
        } finally {
            database.close()
        }
    }

    @Test fun version1UpgradesMemosAndReminderBookkeeping() {
        preferences.edit().putString("region:7", "52.5,13.4,200")
            .putStringSet("posted", setOf("7")).commit()
        context.openOrCreateDatabase(DATABASE_NAME, 0, null).apply {
            execSQL("""
                CREATE TABLE memo (
                    id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, title TEXT NOT NULL,
                    description TEXT NOT NULL, reminderDate INTEGER NOT NULL,
                    reminderLatitude INTEGER NOT NULL, reminderLongitude INTEGER NOT NULL,
                    isDone INTEGER NOT NULL)
            """.trimIndent())
            execSQL("INSERT INTO memo VALUES (7, 'Memo', 'Text', 42, 52, 13, 0)")
            version = 1
            close()
        }
        val database = Room.databaseBuilder(context, Database::class.java, DATABASE_NAME)
            .addMigrations(Database.MIGRATION_1_2, Database.migration2To3(context))
            .allowMainThreadQueries().build()
        try {
            assertEquals("Memo", database.getMemoDao().getMemoById(7)?.title)
            val store = ReminderRepository(database)
            assertTrue(store.registrations().getValue(7).matches(region(7, 52.5, 13.4, 200)))
            assertEquals(setOf(7L), store.posted())
        } finally {
            database.close()
        }
    }

    @Test fun manyPostedIdsCanBeClearedWithoutRemovingRegistrations() {
        val database = Room.inMemoryDatabaseBuilder(context, Database::class.java)
            .allowMainThreadQueries().build()
        try {
            val store = ReminderRepository(database)
            val ids = (1L..1001L).toSet()
            ids.forEach(store::rememberPosted)
            store.remember(region(1, 0.0, 0.0, 10), confirmed = true)
            store.forgetPosted(ids)
            assertTrue(store.posted().isEmpty())
            assertEquals(setOf(1L), store.registrations().keys)
        } finally {
            database.close()
        }
    }

    private fun createVersion2Database() {
        context.openOrCreateDatabase(DATABASE_NAME, 0, null).apply {
            execSQL("""
                CREATE TABLE memo (
                    id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, title TEXT NOT NULL,
                    description TEXT NOT NULL, reminderDate INTEGER NOT NULL,
                    reminderLatitude REAL, reminderLongitude REAL, isDone INTEGER NOT NULL,
                    radiusMeters INTEGER NOT NULL DEFAULT 200, notifiedAt INTEGER, creationToken TEXT)
            """.trimIndent())
            version = 2
            close()
        }
    }

    private fun openDatabase(): Database =
        Room.databaseBuilder(context, Database::class.java, DATABASE_NAME)
            .addMigrations(Database.migration2To3(context))
            .allowMainThreadQueries()
            .build()

    private fun region(id: Long, latitude: Double, longitude: Double, radius: Int) =
        ReminderRegion(id, MemoLocation(latitude, longitude), radius)

    companion object { private const val DATABASE_NAME = "reminder-bookkeeping-migration-test" }
}
