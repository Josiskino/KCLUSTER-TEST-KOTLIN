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
import android.view.View
import android.widget.RemoteViews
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
            .setSubText(context.getString(if (urgent) R.string.urgent else R.string.assignment_channel))
            .setColor(if (urgent) URGENT_COLOR else BRAND_COLOR)
        if (urgent && id != null) {
            // Each button leads somewhere else: Accept opens the mission and accepts it, the map
            // button opens the technician map on the mission, and the body opens the mission.
            val details = PendingIntent.getActivity(
                context, code, missionIntent(id, code, accept = false), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            val map = Intent(context, MainActivity::class.java)
                .setData("fieldops://map/$id/$code".toUri())
                .putExtra(EXTRA_MAP_INTERVENTION, id)
                .putExtra(EXTRA_NOTIFICATION_ID, code)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            val showMap = PendingIntent.getActivity(context, code + 1, map, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            builder.setContentIntent(details)

            fun layout(withBody: Boolean) = RemoteViews(context.packageName, R.layout.notification_assignment).apply {
                setTextViewText(R.id.notification_title, title)
                setTextViewText(R.id.notification_body, body)
                setViewVisibility(R.id.notification_body, if (withBody) View.VISIBLE else View.GONE)
                setTextViewText(R.id.notification_map, context.getString(R.string.view_on_map))
                setOnClickPendingIntent(R.id.notification_map, showMap)
                if (owner != null) {
                    val accept = PendingIntent.getActivity(
                        context, code + 2, missionIntent(id, code, accept = true).putExtra(EXTRA_TECHNICIAN, owner),
                        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                    )
                    setTextViewText(R.id.notification_accept, context.getString(R.string.accept_short))
                    setOnClickPendingIntent(R.id.notification_accept, accept)
                } else {
                    setViewVisibility(R.id.notification_accept, View.GONE)
                }
            }
            builder.setStyle(Notification.DecoratedCustomViewStyle())
                .setCustomContentView(
                    RemoteViews(context.packageName, R.layout.notification_assignment).apply {
                        setTextViewText(R.id.notification_title, title)
                        setTextViewText(R.id.notification_body, body)
                        setViewVisibility(R.id.notification_actions, View.GONE)
                    },
                )
                .setCustomBigContentView(layout(withBody = true))
                .setCustomHeadsUpContentView(layout(withBody = false))
        }
        post(code, builder)
    }

    private fun missionIntent(id: String, code: Int, accept: Boolean) = Intent(context, MainActivity::class.java)
        .setData("fieldops://mission/$id/$code/${if (accept) "accept" else "open"}".toUri())
        .putExtra(EXTRA_OPEN_INTERVENTION, id)
        .putExtra(EXTRA_ACCEPT, accept)
        .putExtra(EXTRA_NOTIFICATION_ID, code)
        .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)

    fun cancel(id: Int) = manager.cancel(id)

    private fun notification(channel: String, title: String, body: String): Notification.Builder =
        Notification.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_stat_fieldops)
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
        const val URGENT_COLOR = 0xFFB3261E.toInt()
        const val BRAND_COLOR = 0xFF6F52ED.toInt()
    }
}
