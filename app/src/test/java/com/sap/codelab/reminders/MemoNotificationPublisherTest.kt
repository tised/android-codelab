package com.sap.codelab.reminders

import android.Manifest
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import com.sap.codelab.R
import com.sap.codelab.testMemo
import com.sap.codelab.view.detail.BUNDLE_MEMO_ID
import com.sap.codelab.view.detail.ViewMemo
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [33])
class MemoNotificationPublisherTest {
    @Test fun excerptsHaveAtMost140CodePointsWithoutSuffixOrBrokenSurrogates() {
        for (length in listOf(0, 139, 140, 141)) {
            val text = "a".repeat(length)
            assertEquals("a".repeat(minOf(140, length)), notificationExcerpt(text))
        }
        val emoji = "a".repeat(139) + "\uD83D\uDE80" + "tail"
        assertEquals("a".repeat(139) + "\uD83D\uDE80", notificationExcerpt(emoji))
    }

    @Test fun publishesExactTitleExcerptIconAndCollisionSafeIdentities() {
        val context = RuntimeEnvironment.getApplication()
        shadowOf(context).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val publisher = MemoNotificationPublisher(context)
        val manager = context.getSystemService(NotificationManager::class.java)
        val text = "a".repeat(141)
        val first = testMemo(1).copy(title = "Exact title", description = text)
        val other = testMemo(1L + (1L shl 32))
        assertTrue(publisher.post(first))
        assertTrue(publisher.post(other))
        val notification = shadowOf(manager).getNotification(first.id.toString(), 0)
        assertEquals("Exact title", notification.extras.getString(Notification.EXTRA_TITLE))
        assertEquals("a".repeat(140), notification.extras.getString(Notification.EXTRA_TEXT))
        assertEquals(R.drawable.ic_location_notification, notification.smallIcon.resId)
        assertEquals(MemoNotificationPublisher.CHANNEL_ID, notification.channelId)
        assertEquals(0, notification.flags and Notification.FLAG_ONLY_ALERT_ONCE)
        assertNotNull(notification.contentIntent)
        val destination = shadowOf(notification.contentIntent).savedIntent
        assertEquals(ViewMemo::class.java.name, destination.component?.className)
        assertEquals(first.id, destination.getLongExtra(BUNDLE_MEMO_ID, -1))
        assertEquals(2, shadowOf(manager).allNotifications.size)
        assertTrue(publisher.post(first.copy(description = "Updated after re-entry")))
        assertEquals(2, shadowOf(manager).allNotifications.size)
        val updated = shadowOf(manager).getNotification(first.id.toString(), 0)
        assertEquals("Updated after re-entry", updated.extras.getString(Notification.EXTRA_TEXT))
        assertEquals(0, updated.flags and Notification.FLAG_ONLY_ALERT_ONCE)
        publisher.cancel(first.id)
        assertEquals(1, shadowOf(manager).allNotifications.size)
        assertNotNull(shadowOf(manager).getNotification(other.id.toString(), 0))
    }

    @Test fun blockedChannelPreventsPosting() {
        val context = RuntimeEnvironment.getApplication()
        val publisher = MemoNotificationPublisher(context)
        val manager = context.getSystemService(NotificationManager::class.java)
        shadowOf(manager).setNotificationsEnabled(false)
        assertFalse(publisher.canPost())
        assertFalse(publisher.post(testMemo()))
        assertTrue(shadowOf(manager).allNotifications.isEmpty())
    }
}
