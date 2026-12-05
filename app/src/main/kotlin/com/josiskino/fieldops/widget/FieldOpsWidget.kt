package com.josiskino.fieldops.widget

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.edit
import androidx.core.net.toUri
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.action.Action
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.josiskino.fieldops.MainActivity
import com.josiskino.fieldops.R
import com.josiskino.fieldops.domain.Intervention
import com.josiskino.fieldops.domain.InterventionMetrics
import com.josiskino.fieldops.domain.InterventionStatus
import com.josiskino.fieldops.domain.OperationsRepository
import com.josiskino.fieldops.domain.Priority
import com.josiskino.fieldops.domain.WorkspacePreferences
import com.josiskino.fieldops.presentation.SeedText
import com.josiskino.fieldops.sync.EXTRA_ACCEPT
import com.josiskino.fieldops.sync.EXTRA_OPEN_INTERVENTION
import com.josiskino.fieldops.sync.EXTRA_OPEN_PANE
import com.josiskino.fieldops.sync.EXTRA_ROUTE_INTERVENTION
import com.josiskino.fieldops.sync.EXTRA_TECHNICIAN
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.flow.first
import org.koin.core.context.GlobalContext

private val ZONE: ZoneId = ZoneId.of("Africa/Douala")
private val INK = Color(0xFF1A1A19)
private val MUTED = Color(0xFF6B6B70)
private val NAVY = Color(0xFF1C2A4D)
private val SOFT = Color(0xFFEFEFF3)
private val GREEN = Color(0xFF0E7A55)
private val RED = Color(0xFFB3261E)
private val VIOLET = Color(0xFF6F52ED)
private val HOUR = DateTimeFormatter.ofPattern("HH:mm")

/** Refreshes every FieldOps home screen widget. */
internal object FieldOpsWidgets {
    suspend fun updateAll(context: Context) {
        DayWidget().updateAll(context)
        UrgentWidget().updateAll(context)
        SyncWidget().updateAll(context)
    }

    /** Called by the sync worker after a run that left nothing to retry. */
    fun markSynced(context: Context) {
        context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE).edit { putLong(LAST_SYNC, System.currentTimeMillis()) }
    }

    internal fun lastSync(context: Context): Instant? =
        context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE).getLong(LAST_SYNC, 0L)
            .takeIf { it > 0 }?.let(Instant::ofEpochMilli)

    private const val PREFERENCES = "fieldops-widgets"
    private const val LAST_SYNC = "last_sync_at"
}

/** Snapshot of the demo technician's day shared by the three widgets. */
private class TechnicianDay(
    val today: List<Intervention>,
    val metrics: InterventionMetrics,
    val next: Intervention?,
    val urgent: Intervention?,
    val pending: Int,
    val technicianId: String,
)

private suspend fun loadDay(): TechnicianDay {
    val dependencies = GlobalContext.get()
    val technician = dependencies.get<WorkspacePreferences>().technicianId.first()
    val assigned = dependencies.get<OperationsRepository>().interventions.first().filter { it.technicianId == technician }
    val date = LocalDate.now(ZONE)
    val today = assigned.filter { it.scheduledAt.atZone(ZONE).toLocalDate() == date }.sortedBy { it.scheduledAt }
    val open = today.filter { it.status == InterventionStatus.SCHEDULED || it.status == InterventionStatus.IN_PROGRESS }
    return TechnicianDay(
        today = today,
        metrics = InterventionMetrics.from(today),
        next = open.firstOrNull(),
        urgent = open.firstOrNull { it.priority == Priority.URGENT && it.acceptedAt == null },
        pending = InterventionMetrics.from(assigned).pending,
        technicianId = technician,
    )
}

private fun Context.openApp(path: String, configure: Intent.() -> Unit = {}): Action =
    actionStartActivity(
        Intent(this, MainActivity::class.java)
            .setData("fieldops://widget/$path".toUri())
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .apply(configure),
    )

class FieldOpsWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = DayWidget()
}

class UrgentWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = UrgentWidget()
}

class SyncWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = SyncWidget()
}

/** "My day": completion ring, next mission and quick actions. */
internal class DayWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val day = loadDay()
        val ring = completionRing(context, day.metrics.completed, day.metrics.eligible)
        val lastSync = FieldOpsWidgets.lastSync(context)
        val next = day.next
        provideContent {
            Column(
                GlanceModifier.fillMaxSize().appWidgetBackground().background(Color.White)
                    .cornerRadius(22.dp).padding(12.dp),
            ) {
                Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        GlanceModifier.size(22.dp).background(NAVY).cornerRadius(6.dp),
                        contentAlignment = Alignment.Center,
                    ) { Label("F", Color.White, 12.sp, bold = true) }
                    Spacer(GlanceModifier.width(8.dp))
                    Box(GlanceModifier.defaultWeight()) { Label(context.getString(R.string.widget_header), INK, 13.sp, bold = true) }
                    val synced = day.pending == 0
                    Label("● ", if (synced) GREEN else VIOLET, 10.sp)
                    Label(syncLabel(context, synced, day.pending, lastSync), if (synced) GREEN else VIOLET, 11.sp, bold = true)
                }
                Spacer(GlanceModifier.height(8.dp))
                Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Image(ImageProvider(ring), contentDescription = null, modifier = GlanceModifier.size(52.dp))
                    Spacer(GlanceModifier.width(12.dp))
                    Column(GlanceModifier.defaultWeight()) {
                        if (next == null) {
                            Label(context.getString(R.string.widget_day_done), INK, 15.sp, bold = true)
                        } else {
                            Label(context.getString(R.string.widget_next_mission), MUTED, 11.sp)
                            Label(
                                "${HOUR.format(next.scheduledAt.atZone(ZONE))} · ${SeedText.localize(context, next.title)}",
                                INK, 14.sp, bold = true, lines = 1,
                            )
                            Label("${next.address} · ${SeedText.localize(context, next.client)}", MUTED, 12.sp)
                        }
                    }
                }
                Spacer(GlanceModifier.height(8.dp).defaultWeight())
                Row(GlanceModifier.fillMaxWidth()) {
                    if (next != null) {
                        Pill(
                            context.getString(R.string.directions), NAVY, Color.White,
                            context.openApp("route/${next.id}") { putExtra(EXTRA_ROUTE_INTERVENTION, next.id) },
                            GlanceModifier.defaultWeight(),
                        )
                        Spacer(GlanceModifier.width(8.dp))
                    }
                    Pill(
                        context.getString(R.string.widget_open_list), SOFT, INK,
                        context.openApp("list") { putExtra(EXTRA_OPEN_PANE, "list") },
                        GlanceModifier.defaultWeight(),
                    )
                }
            }
        }
    }
}

/** Red card for the next urgent mission, with an Accept shortcut. */
internal class UrgentWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val day = loadDay()
        val urgent = day.urgent
        provideContent {
            if (urgent == null) {
                Column(
                    GlanceModifier.fillMaxSize().appWidgetBackground().background(Color.White).cornerRadius(22.dp)
                        .padding(12.dp).clickable(context.openApp("list") { putExtra(EXTRA_OPEN_PANE, "list") }),
                ) {
                    Label(context.getString(R.string.widget_urgent_label), MUTED, 12.sp, bold = true)
                    Spacer(GlanceModifier.height(8.dp))
                    Label(context.getString(R.string.widget_no_urgent), INK, 16.sp, bold = true, lines = 3)
                }
            } else {
                val deadline = HOUR.format(urgent.scheduledAt.plus(Duration.ofMinutes(90)).atZone(ZONE))
                Column(
                    GlanceModifier.fillMaxSize().appWidgetBackground().background(RED).cornerRadius(22.dp).padding(12.dp)
                        .clickable(context.openApp("open/${urgent.id}") { putExtra(EXTRA_OPEN_INTERVENTION, urgent.id) }),
                ) {
                    Label(context.getString(R.string.widget_urgent_label), Color.White.copy(alpha = 0.8f), 11.sp, bold = true)
                    Spacer(GlanceModifier.height(2.dp))
                    Label(urgent.reference, Color.White, 15.sp, bold = true)
                    Label(SeedText.localize(context, urgent.title), Color.White, 13.sp, bold = true, lines = 2)
                    Label(context.getString(R.string.widget_deadline, urgent.address, deadline), Color.White.copy(alpha = 0.85f), 11.sp)
                    Spacer(GlanceModifier.defaultWeight())
                    Pill(
                        context.getString(R.string.accept_short), Color.White, RED,
                        context.openApp("accept/${urgent.id}") {
                            putExtra(EXTRA_OPEN_INTERVENTION, urgent.id)
                            putExtra(EXTRA_ACCEPT, true)
                            putExtra(EXTRA_TECHNICIAN, day.technicianId)
                        },
                        GlanceModifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}

/** Count of changes waiting for the network. */
internal class SyncWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val day = loadDay()
        val lastSync = FieldOpsWidgets.lastSync(context)
        provideContent {
            Column(
                GlanceModifier.fillMaxSize().appWidgetBackground().background(Color.White).cornerRadius(22.dp).padding(12.dp)
                    .clickable(context.openApp("sync") { putExtra(EXTRA_OPEN_PANE, "sync") }),
            ) {
                Label(context.getString(R.string.widget_to_sync), VIOLET, 11.sp, bold = true)
                Spacer(GlanceModifier.height(2.dp))
                Label(day.pending.toString(), INK, 34.sp)
                Label(
                    if (day.pending == 0) context.getString(R.string.sync_up_to_date)
                    else context.resources.getQuantityString(R.plurals.widget_pending_changes, day.pending, day.pending),
                    INK, 12.sp, lines = 2,
                )
                Spacer(GlanceModifier.defaultWeight())
                Label(
                    lastSync?.let { context.getString(R.string.widget_updated_at, HOUR.format(it.atZone(ZoneId.systemDefault()))) }
                        ?: context.getString(R.string.widget_never_synced),
                    MUTED, 11.sp, lines = 2,
                )
            }
        }
    }
}

private fun syncLabel(context: Context, synced: Boolean, pending: Int, lastSync: Instant?): String {
    if (!synced) return context.resources.getQuantityString(R.plurals.widget_pending_changes, pending, pending)
    val minutes = lastSync?.let { Duration.between(it, Instant.now()).toMinutes() } ?: return context.getString(R.string.sync_up_to_date)
    return if (minutes < 1) context.getString(R.string.widget_synced_now) else context.getString(R.string.widget_synced_ago, minutes)
}

/** Glance has no determinate circular progress, so the ring is drawn into a bitmap. */
private fun completionRing(context: Context, completed: Int, total: Int): Bitmap {
    val density = context.resources.displayMetrics.density
    val size = (52 * density).toInt()
    val stroke = 6 * density
    val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val bounds = RectF(stroke / 2, stroke / 2, size - stroke / 2, size - stroke / 2)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = stroke
        strokeCap = Paint.Cap.ROUND
    }
    paint.color = SOFT.toArgb()
    canvas.drawArc(bounds, 0f, 360f, false, paint)
    if (total > 0 && completed > 0) {
        paint.color = GREEN.toArgb()
        canvas.drawArc(bounds, -90f, 360f * completed / total, false, paint)
    }
    val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = INK.toArgb()
        textSize = 13 * density
        isFakeBoldText = true
        textAlign = Paint.Align.CENTER
    }
    canvas.drawText("$completed/$total", size / 2f, size / 2f - (text.descent() + text.ascent()) / 2, text)
    return bitmap
}

@Composable
private fun Label(value: String, color: Color, size: TextUnit, bold: Boolean = false, lines: Int = 1) {
    Text(
        value,
        maxLines = lines,
        style = TextStyle(
            color = ColorProvider(color),
            fontSize = size,
            fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
        ),
    )
}

@Composable
private fun Pill(label: String, background: Color, content: Color, action: Action, modifier: GlanceModifier, height: Dp = 34.dp) {
    Box(
        modifier.height(height).background(background).cornerRadius(12.dp).clickable(action),
        contentAlignment = Alignment.Center,
    ) { Label(label, content, 13.sp, bold = true) }
}
