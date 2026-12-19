package com.sap.codelab.reminders

import android.app.Application
import android.content.Context
import androidx.room.Room
import com.sap.codelab.FakeMemoRepository
import com.sap.codelab.model.Memo
import com.sap.codelab.repository.Database
import com.sap.codelab.repository.ReminderRepository
import com.sap.codelab.testMemo
import java.io.IOException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [33])
class GeolocationNotificationManagerTest {
    private lateinit var context: Context
    private lateinit var database: Database
    private lateinit var store: ReminderRepository
    private lateinit var repository: FakeMemoRepository
    private lateinit var gateway: FakeGateway
    private lateinit var notifications: FakeNotifications
    private var missing: Int? = null

    @Before fun setup() {
        context = RuntimeEnvironment.getApplication()
        database = Room.inMemoryDatabaseBuilder(context, Database::class.java).allowMainThreadQueries().build()
        store = ReminderRepository(database)
        repository = FakeMemoRepository()
        gateway = FakeGateway()
        notifications = FakeNotifications()
    }
    @After fun cleanup() { database.close() }
    private fun manager() = GeolocationNotificationManager(repository, gateway, notifications, store) { missing }

    @Test fun capacityIsOldestFirstAndPromotesAfterCompletion() = runTest {
        (101L downTo 1).forEach { repository.rows[it] = testMemo(it) }
        val manager = manager()
        manager.reconcile()
        assertEquals((1L..100).toList(), gateway.active.keys.sorted())
        manager.reconcile(enteredIds = listOf(1, 1))
        assertEquals(listOf(1L), notifications.posts)
        assertNotNull(repository.getMemoById(1)?.notifiedAt)
        assertFalse(requireNotNull(repository.getMemoById(1)).isDone)
        assertEquals((1L..100).toList(), gateway.active.keys.sorted())
        manager.reconcile(enteredIds = listOf(1))
        assertEquals(listOf(1L, 1L), notifications.posts)
        repository.setCompleted(1, true)
        manager.reconcile()
        assertEquals((2L..101).toList(), gateway.active.keys.sorted())
    }

    @Test fun previouslyDeliveredReminderIsReactivatedAndAlertsAgain() = runTest {
        repository.rows[1] = testMemo().copy(notifiedAt = 123)
        store.rememberPosted(1)
        manager().reconcile()
        assertTrue(1L in gateway.active)
        assertEquals(listOf(1L), gateway.added)
        val restartedManager = manager()
        restartedManager.reconcile(enteredIds = listOf(1))
        restartedManager.reconcile(enteredIds = listOf(1))
        assertEquals(listOf(1L, 1L), notifications.posts)
        assertEquals(123L, repository.getMemoById(1)?.notifiedAt)
        assertTrue(1L in gateway.active)
        assertEquals(listOf(1L), gateway.added)
        repository.delete(1)
        restartedManager.reconcile(enteredIds = listOf(1))
        assertEquals(listOf(1L, 1L), notifications.posts)
        assertTrue(gateway.active.isEmpty())
        assertTrue(1L in notifications.cancelled)
    }

    @Test fun reopeningDeliveredMemoRestoresReminderAndAllowsAnotherEntry() = runTest {
        repository.rows[1] = testMemo().copy(notifiedAt = 123)
        val manager = manager()
        manager.reconcile()
        manager.reconcile(enteredIds = listOf(1))
        repository.setCompleted(1, true)
        manager.reconcile(enteredIds = listOf(1))
        assertTrue(gateway.active.isEmpty())
        assertEquals(listOf(1L), notifications.posts)
        assertTrue(1L in notifications.cancelled)

        repository.setCompleted(1, false)
        manager.reconcile()
        assertTrue(1L in gateway.active)
        manager.reconcile(enteredIds = listOf(1))
        assertEquals(listOf(1L, 1L), notifications.posts)
        assertEquals(123L, repository.getMemoById(1)?.notifiedAt)
    }

    @Test fun repeatedReconcileIsIdempotentButRebootForcesRegistration() = runTest {
        repository.rows[1] = testMemo()
        val manager = manager()
        manager.reconcile()
        manager.reconcile()
        assertEquals(1, gateway.added.size)
        gateway.active.clear()
        manager.reconcile(force = true)
        assertEquals(2, gateway.added.size)
        assertEquals(200, gateway.active[1]?.radiusMeters)
    }

    @Test fun changedRegionIsRegisteredAgain() = runTest {
        repository.rows[1] = testMemo()
        val manager = manager()
        manager.reconcile()
        repository.rows[1] = requireNotNull(repository.rows[1]).copy(radiusMeters = 300)
        manager.reconcile()
        assertEquals(listOf(1L, 1L), gateway.added)
        assertEquals(300, gateway.active[1]?.radiusMeters)
        assertTrue(requireNotNull(store.registrations()[1]).confirmed)
    }

    @Test fun deletedAndCompletedRowsIgnoreStaleEventsAndCancelNotifications() = runTest {
        (1L..3).forEach { repository.rows[it] = testMemo(it) }
        val manager = manager()
        manager.reconcile()
        manager.reconcile(enteredIds = listOf(1))
        repository.setCompleted(1, true)
        repository.setCompleted(2, true)
        repository.delete(3)
        manager.reconcile(enteredIds = listOf(1, 2, 3, 404))
        assertEquals(listOf(1L), notifications.posts)
        assertTrue(1L in notifications.cancelled)
        assertTrue(gateway.active.isEmpty())
        assertTrue(store.registrations().isEmpty())
    }

    @Test fun blockedNotificationsDoNotMarkDeliveryAndCanAlertLater() = runTest {
        repository.rows[1] = testMemo()
        val manager = manager()
        manager.reconcile()
        notifications.enabled = false
        manager.reconcile(enteredIds = listOf(1))
        assertNull(repository.getMemoById(1)?.notifiedAt)
        notifications.enabled = true
        manager.reconcile(enteredIds = listOf(1))
        assertNotNull(repository.getMemoById(1)?.notifiedAt)
    }

    @Test fun capabilityLossUnregistersAndRecoveryReactivates() = runTest {
        repository.rows[1] = testMemo()
        val manager = manager()
        manager.reconcile()
        missing = 42
        assertEquals(42, manager.reconcile(enteredIds = listOf(1)))
        assertTrue(gateway.active.isEmpty())
        assertNull(repository.getMemoById(1)?.notifiedAt)
        missing = null
        manager.reconcile()
        assertTrue(1L in gateway.active)
    }

    @Test fun failedOrInterruptedRegistrationIsRetriedAndCanBeDeleted() = runTest {
        repository.rows[1] = testMemo()
        gateway.failAdd = true
        try {
            manager().reconcile()
            fail("Expected registration failure")
        } catch (_: GeofenceFailure) { }
        assertFalse(requireNotNull(store.registrations()[1]).confirmed)
        gateway.failAdd = false
        manager().reconcile()
        assertTrue(requireNotNull(store.registrations()[1]).confirmed)
        // Simulate process death after attempting registration but before confirming it.
        store.remember(requireNotNull(gateway.active[1]), confirmed = false)
        repository.delete(1)
        manager().reconcile()
        assertTrue(gateway.active.isEmpty())
        assertTrue(store.registrations().isEmpty())
    }

    @Test fun removalFailureRetainsBookkeepingForRetry() = runTest {
        repository.rows[1] = testMemo()
        manager().reconcile()
        repository.delete(1)
        gateway.failRemove = true
        try { manager().reconcile(); fail("Expected removal failure") } catch (_: GeofenceFailure) { }
        assertTrue(store.registrations().containsKey(1))
        gateway.failRemove = false
        manager().reconcile()
        assertTrue(store.registrations().isEmpty())
    }

    @Test fun batchingAndCandidateCountsIncludeOnlyEligibleMemos() = runTest {
        assertTrue(reminderCandidates(emptyList()).isEmpty())
        val memos = (1L..100).map(::testMemo) +
            testMemo(101).copy(isDone = true) + testMemo(102).copy(notifiedAt = 1) +
            testMemo(103).copy(reminderLongitude = null)
        assertEquals(101, reminderCandidates(memos).size)
        repository.rows.putAll((1L..3).associateWith(::testMemo))
        manager().reconcile(enteredIds = listOf(1, 2, 3))
        assertEquals(listOf(1L, 2L, 3L), notifications.posts)
    }

    @Test fun onlyExplicitOptOutSuppressesCapacityWarning() {
        context.getSharedPreferences("reminder_warnings", 0).edit().clear().commit()
        assertFalse(ReminderPreferences(context).capacityWarningSuppressed)
        assertFalse(ReminderPreferences(context).capacityWarningSuppressed)
        ReminderPreferences(context).suppressCapacityWarning()
        assertTrue(ReminderPreferences(context).capacityWarningSuppressed)
    }
}

private class FakeGateway : GeofenceGateway {
    val active = mutableMapOf<Long, ReminderRegion>()
    val added = mutableListOf<Long>()
    var failAdd = false
    var failRemove = false
    override suspend fun add(regions: List<ReminderRegion>) {
        if (failAdd) throw GeofenceFailure(true, IOException("registration failed"))
        regions.forEach { active[it.id] = it; added.add(it.id) }
    }
    override suspend fun remove(ids: List<Long>) {
        if (ids.isNotEmpty() && failRemove) throw GeofenceFailure(true, IOException("removal failed"))
        ids.forEach(active::remove)
    }
}

private class FakeNotifications : ReminderNotifications {
    val posts = mutableListOf<Long>()
    val cancelled = mutableListOf<Long>()
    var enabled = true
    override fun canPost() = enabled
    override fun post(memo: Memo): Boolean {
        if (!enabled) return false
        posts.add(memo.id)
        return true
    }
    override fun cancel(id: Long) { cancelled.add(id) }
}
