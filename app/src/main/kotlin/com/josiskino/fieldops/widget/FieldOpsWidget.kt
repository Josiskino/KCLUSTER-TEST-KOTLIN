package com.josiskino.fieldops.widget

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import androidx.glance.Button
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.LinearProgressIndicator
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Column
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.josiskino.fieldops.MainActivity
import com.josiskino.fieldops.R
import com.josiskino.fieldops.presentation.SeedText
import com.josiskino.fieldops.domain.InterventionMetrics
import com.josiskino.fieldops.domain.InterventionStatus
import com.josiskino.fieldops.domain.OperationsRepository
import com.josiskino.fieldops.domain.Priority
import com.josiskino.fieldops.domain.WorkspacePreferences
import com.josiskino.fieldops.sync.EXTRA_MAP_INTERVENTION
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.flow.first
import org.koin.core.context.GlobalContext

class FieldOpsWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = FieldOpsWidget()
}

internal class FieldOpsWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val dependencies = GlobalContext.get()
        val technician = dependencies.get<WorkspacePreferences>().technicianId.first()
        val zone = ZoneId.of("Africa/Douala")
        val today = LocalDate.now(zone)
        val assigned = dependencies.get<OperationsRepository>().interventions.first().filter { it.technicianId == technician }
        val todays = assigned.filter { it.scheduledAt.atZone(zone).toLocalDate() == today }
        val metrics = InterventionMetrics.from(todays)
        val upcoming = todays.filter { it.status == InterventionStatus.SCHEDULED }
        val urgent = upcoming.firstOrNull { it.priority == Priority.URGENT }
        val next = urgent ?: upcoming.firstOrNull()
        val pending = InterventionMetrics.from(assigned).pending
        val open = Intent(context, MainActivity::class.java).apply {
            next?.let {
                setData("fieldops://widget/${it.id}".toUri())
                putExtra(EXTRA_MAP_INTERVENTION, it.id)
            }
        }

        provideContent {
            Column(
                GlanceModifier.fillMaxSize().appWidgetBackground()
                    .background(Color.White).cornerRadius(20.dp).padding(14.dp),
            ) {
                WidgetText(context.getString(R.string.widget_title), emphasis = true)
                WidgetText(context.getString(R.string.completion_summary, metrics.completed, metrics.eligible))
                Spacer(GlanceModifier.height(6.dp))
                LinearProgressIndicator(
                    progress = metrics.completion, modifier = GlanceModifier.fillMaxWidth(),
                    color = ColorProvider(Color(0xFF6F52ED)),
                )
                Spacer(GlanceModifier.height(8.dp))
                WidgetText(context.getString(R.string.widget_pending, pending))
                if (next != null) {
                    WidgetText(
                        "${context.getString(if (urgent != null) R.string.urgent else R.string.widget_next)} · ${SeedText.localize(context, next.title)}",
                        emphasis = true,
                    )
                }
                Button(
                    context.getString(if (next != null) R.string.view_on_map else R.string.list),
                    onClick = actionStartActivity(open),
                )
            }
        }
    }
}

@Composable
private fun WidgetText(value: String, emphasis: Boolean = false) {
    Text(
        value,
        maxLines = if (emphasis) 2 else 1,
        style = TextStyle(
            color = ColorProvider(Color(0xFF1A1A19)),
            fontSize = if (emphasis) 14.sp else 12.sp,
            fontWeight = if (emphasis) FontWeight.Bold else FontWeight.Normal,
        ),
    )
}
