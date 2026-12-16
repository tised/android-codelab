package com.sap.codelab.reminders

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.TaskStackBuilder
import com.sap.codelab.R
import com.sap.codelab.model.Memo
import com.sap.codelab.view.detail.BUNDLE_MEMO_ID
import com.sap.codelab.view.detail.ViewMemo

internal interface ReminderNotifications {
    fun canPost(): Boolean
    fun post(memo: Memo): Boolean
    fun cancel(id: Long)
}

internal fun notificationExcerpt(text: String): String =
    text.substring(0, text.offsetByCodePoints(0, minOf(140, text.codePointCount(0, text.length))))

internal class MemoNotificationPublisher(private val context: Context) : ReminderNotifications {
    private val manager = context.getSystemService(NotificationManager::class.java)

    init {
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, context.getString(R.string.reminder_channel_name),
                NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = context.getString(R.string.reminder_channel_description)
            }
        )
    }

    override fun canPost(): Boolean =
        NotificationManagerCompat.from(context).areNotificationsEnabled() &&
            manager.getNotificationChannel(CHANNEL_ID)?.importance != NotificationManager.IMPORTANCE_NONE

    @android.annotation.SuppressLint("MissingPermission")
    override fun post(memo: Memo): Boolean {
        if (!canPost()) return false
        val intent = Intent(context, ViewMemo::class.java)
            .setData(Uri.parse("memo://detail/${memo.id}"))
            .putExtra(BUNDLE_MEMO_ID, memo.id)
        val pending = TaskStackBuilder.create(context).addNextIntentWithParentStack(intent)
            .getPendingIntent(0, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val text = notificationExcerpt(memo.description)
        manager.notify(memo.id.toString(), 0, NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_location_notification)
            .setContentTitle(memo.title).setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(pending).setAutoCancel(true).setOnlyAlertOnce(true).build())
        return true
    }

    override fun cancel(id: Long) = manager.cancel(id.toString(), 0)

    companion object {
        const val CHANNEL_ID = "memo_arrivals"
    }
}
