package com.sap.codelab.repository

import android.content.Context
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.sap.codelab.model.Memo
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ReminderDatabaseTest {
    private val context: Context get() = InstrumentationRegistry.getInstrumentation().targetContext

    @After fun cleanup() { context.deleteDatabase(TEST_DATABASE) }

    @Test fun migrationPreservesMemoDataWithoutInventingLocations() {
        context.openOrCreateDatabase(TEST_DATABASE, 0, null).apply {
            execSQL("""
                CREATE TABLE memo (
                    id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, title TEXT NOT NULL,
                    description TEXT NOT NULL, reminderDate INTEGER NOT NULL,
                    reminderLatitude INTEGER NOT NULL, reminderLongitude INTEGER NOT NULL,
                    isDone INTEGER NOT NULL)
            """.trimIndent())
            execSQL("INSERT INTO memo VALUES (1, 'Legacy', 'Text', 42, 0, 0, 1)")
            execSQL("INSERT INTO memo VALUES (2, 'Located', 'Content', 99, 52, 13, 0)")
            execSQL("INSERT INTO memo VALUES (3, 'Invalid', 'Bad latitude', 0, 100, 13, 0)")
            version = 1
            close()
        }
        Room.databaseBuilder(context, Database::class.java, TEST_DATABASE)
            .addMigrations(Database.MIGRATION_1_2, Database.migration2To3(context)).build().let { database ->
            try {
                val dao = database.getMemoDao()
                val legacy = requireNotNull(dao.getMemoById(1))
                assertEquals(3, database.openHelper.writableDatabase.version)
                database.openHelper.writableDatabase.query(
                    "SELECT name FROM sqlite_master WHERE type = 'index' AND tbl_name = 'memo'"
                ).use { cursor -> assertFalse(cursor.moveToFirst()) }
                assertEquals("Legacy", legacy.title)
                assertEquals("Text", legacy.description)
                assertEquals(42L, legacy.reminderDate)
                assertTrue(legacy.isDone)
                assertNull(legacy.location)
                assertEquals(200, legacy.radiusMeters)
                assertNull(legacy.notifiedAt)
                val located = requireNotNull(dao.getMemoById(2))
                assertEquals(52.0, requireNotNull(located.reminderLatitude), 0.0)
                assertEquals(13.0, requireNotNull(located.reminderLongitude), 0.0)
                assertTrue(located.isReminderEligible)
                assertNull(dao.getMemoById(3)?.location)
                val id = dao.insert(memo())
                assertTrue(id > 3)
            } finally {
                database.close()
            }
            }
    }

    @Test fun fractionalLocationsCompletionAndDeletionKeepTheirContracts() {
        Room.inMemoryDatabaseBuilder(context, Database::class.java).build().let { database ->
            try {
            val dao = database.getMemoDao()
            val id = dao.insert(memo().copy(creationToken = "test-draft"))
            assertEquals(id, dao.findCreation("test-draft"))
            val saved = requireNotNull(dao.getMemoById(id))
            assertEquals(52.520008, requireNotNull(saved.reminderLatitude), 0.0)
            assertEquals(13.404954, requireNotNull(saved.reminderLongitude), 0.0)
            assertEquals(10, saved.radiusMeters)
            dao.markNotified(id, 1234)
            dao.setCompleted(id, true)
            dao.markNotified(id, 5678)
            assertEquals(1234L, dao.getMemoById(id)?.notifiedAt)
            assertTrue(requireNotNull(dao.getMemoById(id)).isDone)
            assertTrue(dao.getOpen().isEmpty())
            dao.setCompleted(id, false)
            val reopened = requireNotNull(dao.getMemoById(id))
            assertFalse(reopened.isDone)
            assertEquals(1234L, reopened.notifiedAt)
            assertEquals(saved.copy(notifiedAt = 1234), reopened)
            assertEquals(listOf(id), dao.getOpen().map { it.id })
            dao.delete(id)
            assertNull(dao.getMemoById(id))
            assertTrue(dao.getAll().isEmpty())
            } finally {
                database.close()
            }
        }
    }

    @Test fun zeroZeroIsValidForNewMemosAndQueriesAreOrderedById() {
        Room.inMemoryDatabaseBuilder(context, Database::class.java).build().let { database ->
            try {
            val dao = database.getMemoDao()
            dao.insert(memo().copy(id = 100))
            dao.insert(memo().copy(id = 2, reminderLatitude = 0.0, reminderLongitude = 0.0))
            assertEquals(listOf(2L, 100L), dao.getAll().map { it.id })
            assertTrue(requireNotNull(dao.getMemoById(2)).isReminderEligible)
            } finally {
                database.close()
            }
        }
    }

    @Test fun insertingAnExistingIdRetainsOriginalReplaceBehavior() {
        val database = Room.inMemoryDatabaseBuilder(context, Database::class.java).build()
        try {
            val dao = database.getMemoDao()
            val original = memo().copy(id = 7)
            dao.insert(original)
            val replacement = original.copy(title = "Replaced title", radiusMeters = 1000)
            assertEquals(7L, dao.insert(replacement))
            assertEquals(listOf(replacement), dao.getAll())
        } finally {
            database.close()
        }
    }

    private fun memo() = Memo(0, "Test reminder", "Test note", 0, 52.520008, 13.404954, radiusMeters = 10)

    companion object { private const val TEST_DATABASE = "reminder-migration-test" }
}
