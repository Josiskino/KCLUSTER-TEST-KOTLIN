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
import android.os.VibrationEffect
import androidx.core.net.toUri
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
            NotificationChannel(ASSIGNMENT_CHANNEL, context.getString(R.string.assignment_channel), NotificationManager.IMPORTANCE_DEFAULT),
        )
        manager.createNotificationChannel(
            NotificationChannel(URGENT_CHANNEL, context.getString(R.string.urgent_channel), NotificationManager.IMPORTANCE_HIGH)
                .apply {
                    enableVibration(true)
                    val pattern = longArrayOf(0, 250, 120, 250, 120, 500)
                    if (Build.VERSION.SDK_INT >= 35) {
                        setVibrationEffect(VibrationEffect.createWaveform(pattern, -1))
                    } else vibrationPattern = pattern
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

    fun assignment(eventId: String?, urgent: Boolean, title: String, body: String, id: String?, owner: String?) {
        val code = eventId?.hashCode() ?: URGENT_ID
        val channel = if (urgent) URGENT_CHANNEL else ASSIGNMENT_CHANNEL
        val builder = notification(channel, title, body).setCategory(Notification.CATEGORY_MESSAGE)
            .setOnlyAlertOnce(true)
        if (urgent && id != null) {
            val map = Intent(context, MainActivity::class.java)
                .setData("fieldops://map/$id/$code".toUri())
                .putExtra(EXTRA_MAP_INTERVENTION, id)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            val view = PendingIntent.getActivity(context, code, map, PendingIntent.FLAG_IMMUTABLE)
            builder.setContentIntent(view)
            if (owner != null) {
                val accept = Intent(context, AssignmentNotificationAction::class.java)
                    .setData("fieldops://accept/$id/$code".toUri())
                    .putExtra(EXTRA_MAP_INTERVENTION, id)
                    .putExtra(EXTRA_TECHNICIAN, owner)
                builder.addAction(Notification.Action.Builder(
                    null, context.getString(R.string.accept_intervention),
                    PendingIntent.getBroadcast(context, code, accept, PendingIntent.FLAG_IMMUTABLE),
                ).build())
            }
            builder.addAction(Notification.Action.Builder(null, context.getString(R.string.view_on_map), view).build())
        }
        post(code, builder)
    }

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
        const val ASSIGNMENT_CHANNEL = "fieldops_assignments"
        const val URGENT_CHANNEL = "fieldops_urgent"
        const val SYNC_ID = 1
        const val URGENT_ID = 2
    }
}
