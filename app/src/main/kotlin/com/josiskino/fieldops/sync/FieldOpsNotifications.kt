package com.josiskino.fieldops.sync

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import com.josiskino.fieldops.MainActivity
import com.josiskino.fieldops.R
import com.josiskino.fieldops.domain.SyncProgress
import com.josiskino.fieldops.domain.SyncReport

internal class FieldOpsNotifications(private val context: Context) {
    private val manager = requireNotNull(context.getSystemService(NotificationManager::class.java))

    fun createChannels() {
        manager.createNotificationChannel(
            NotificationChannel(SYNC_CHANNEL, context.getString(R.string.sync), NotificationManager.IMPORTANCE_LOW),
        )
        manager.createNotificationChannel(
            NotificationChannel(URGENT_CHANNEL, context.getString(R.string.urgent_channel), NotificationManager.IMPORTANCE_HIGH)
                .apply {
                    enableVibration(true)
                    vibrationPattern = longArrayOf(0, 250, 120, 250, 120, 500)
                },
        )
    }

    fun syncProgress(progress: SyncProgress) = post(
        SYNC_ID,
        notification(SYNC_CHANNEL, context.getString(R.string.sync), context.getString(R.string.sync_start))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(progress.total, progress.processed, false),
    )

    fun syncFinished(report: SyncReport) = post(
        SYNC_ID,
        notification(
            SYNC_CHANNEL,
            context.getString(R.string.sync),
            context.getString(R.string.sync_result, report.sent, report.retryable, report.conflicts + report.rejected),
        ),
    )

    fun urgent(title: String, body: String) = post(
        URGENT_ID,
        notification(URGENT_CHANNEL, title, body).setCategory(Notification.CATEGORY_MESSAGE),
    )

    private fun notification(channel: String, title: String, body: String): Notification.Builder =
        Notification.Builder(context, channel)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(title)
            .setContentText(body)
            .setContentIntent(
                PendingIntent.getActivity(
                    context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
                ),
            )
            .setAutoCancel(true)

    private fun post(id: Int, notification: Notification.Builder) {
        if (Build.VERSION.SDK_INT < 33 ||
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        ) {
            manager.notify(id, notification.build())
        }
    }

    private companion object {
        const val SYNC_CHANNEL = "fieldops_sync"
        const val URGENT_CHANNEL = "fieldops_urgent"
        const val SYNC_ID = 1
        const val URGENT_ID = 2
    }
}
