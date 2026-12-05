package com.josiskino.fieldops.presentation

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.josiskino.fieldops.R
import com.josiskino.fieldops.domain.Intervention
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.TemporalAdjusters

private const val SLOT_MINUTES = 90L
private val HOUR_HEIGHT = 92.dp

/**
 * Agenda laid out like the Ashum agenda: month selector, a swipeable week strip, the selected day
 * banner, then an hourly timeline whose cards carry a status-coloured edge.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CalendarPane(
    interventions: List<Intervention>,
    onSelect: (String) -> Unit,
    technicianNames: Map<String, String> = emptyMap(),
) {
    val locale = LocalConfiguration.current.locales[0]
    val today = LocalDate.now(DOUALA)
    var selectedEpochDay by rememberSaveable { mutableStateOf(today.toEpochDay()) }
    val selected = LocalDate.ofEpochDay(selectedEpochDay)
    var choosingMonth by remember { mutableStateOf(false) }
    val byDay = remember(interventions) {
        interventions.groupBy { it.scheduledAt.atZone(DOUALA).toLocalDate() }
    }
    val dayItems = byDay[selected].orEmpty().sortedBy { it.scheduledAt }

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                Modifier.clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button) { choosingMonth = true }
                    .padding(vertical = 6.dp, horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    selected.format(DateTimeFormatter.ofPattern("LLLL yyyy", locale)).replaceFirstChar { it.titlecase(locale) },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                )
                Icon(Icons.Default.KeyboardArrowDown, stringResource(R.string.choose_month), tint = MaterialTheme.colorScheme.primary)
            }
            Spacer(Modifier.weight(1f))
            TextButton(onClick = { selectedEpochDay = today.toEpochDay() }, enabled = selected != today) {
                Text(stringResource(R.string.today))
            }
        }

        WeekStrip(
            selected = selected,
            today = today,
            hasItems = { byDay.containsKey(it) },
            onSelect = { selectedEpochDay = it.toEpochDay() },
        )

        Box(
            Modifier.fillMaxWidth().padding(16.dp)
                .background(MaterialTheme.colorScheme.surfaceContainer, RoundedCornerShape(8.dp))
                .padding(16.dp),
        ) {
            Text(
                selected.format(DateTimeFormatter.ofPattern("EEEE d MMM yyyy", locale)).uppercase(locale),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        if (dayItems.isEmpty()) {
            Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                Text(
                    stringResource(R.string.calendar_empty),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        } else {
            DayTimeline(dayItems, Modifier.weight(1f), technicianNames, onSelect)
        }
    }

    if (choosingMonth) {
        ModalBottomSheet(onDismissRequest = { choosingMonth = false }, containerColor = MaterialTheme.colorScheme.surface) {
            val current = YearMonth.from(selected)
            val months = (-12..12).map { YearMonth.from(today).plusMonths(it.toLong()) }
            val state = rememberLazyListState(initialFirstVisibleItemIndex = (months.indexOf(current) - 3).coerceAtLeast(0))
            Text(
                stringResource(R.string.choose_month),
                Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            LazyColumn(Modifier.heightIn(max = 420.dp), state = state) {
                items(months, key = { it.toString() }) { month ->
                    val active = month == current
                    Text(
                        month.format(DateTimeFormatter.ofPattern("LLLL yyyy", locale)).replaceFirstChar { it.titlecase(locale) },
                        Modifier.fillMaxWidth()
                            .clickable {
                                val day = if (month == YearMonth.from(today)) today else month.atDay(1)
                                selectedEpochDay = day.toEpochDay()
                                choosingMonth = false
                            }
                            .padding(horizontal = 20.dp, vertical = 14.dp),
                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun WeekStrip(
    selected: LocalDate,
    today: LocalDate,
    hasItems: (LocalDate) -> Boolean,
    onSelect: (LocalDate) -> Unit,
) {
    val locale = LocalConfiguration.current.locales[0]
    val monday = selected.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    var drag by remember { mutableStateOf(0f) }
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp)
            .pointerInput(selected) {
                // Swipe to the previous or next week, as in the Ashum agenda.
                detectHorizontalDragGestures(
                    onDragStart = { drag = 0f },
                    onDragEnd = {
                        if (drag < -80f) onSelect(selected.plusWeeks(1))
                        if (drag > 80f) onSelect(selected.minusWeeks(1))
                    },
                ) { _, amount -> drag += amount }
            },
        horizontalArrangement = Arrangement.SpaceEvenly,
    ) {
        (0L until 7L).forEach { offset ->
            val date = monday.plusDays(offset)
            val active = date == selected
            Column(
                Modifier.weight(1f).clip(RoundedCornerShape(12.dp))
                    .clickable(role = Role.Tab) { onSelect(date) }
                    .padding(vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    date.dayOfWeek.getDisplayName(TextStyle.SHORT, locale).trimEnd('.').replaceFirstChar { it.titlecase(locale) },
                    fontSize = 12.sp,
                    color = colors.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                Box(
                    Modifier.size(32.dp).background(if (active) colors.onSurface else colors.surface.copy(alpha = 0f), CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        date.dayOfMonth.toString(),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = when {
                            active -> colors.surface
                            date == today -> colors.primary
                            else -> colors.onSurface
                        },
                    )
                }
                Spacer(Modifier.height(4.dp))
                Box(
                    Modifier.size(4.dp).background(if (hasItems(date)) colors.primary else colors.surface.copy(alpha = 0f), CircleShape),
                )
            }
        }
    }
}

@Composable
private fun DayTimeline(items: List<Intervention>, modifier: Modifier, technicianNames: Map<String, String>, onSelect: (String) -> Unit) {
    val state = rememberLazyListState()
    val firstHour = items.first().scheduledAt.atZone(DOUALA).hour
    LaunchedEffect(items.first().id) { state.scrollToItem((firstHour - 1).coerceAtLeast(0)) }
    LazyColumn(modifier.padding(horizontal = 16.dp), state = state) {
        items((0..23).toList(), key = { it }) { hour ->
            val slot = items.filter { it.scheduledAt.atZone(DOUALA).hour == hour }
            // Several missions in the same hour stack vertically and the hour grows to fit them.
            Row(Modifier.fillMaxWidth().heightIn(min = HOUR_HEIGHT)) {
                Text(
                    "%02d:00".format(hour),
                    Modifier.width(50.dp),
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Column(Modifier.weight(1f)) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Column(
                        Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        slot.forEach { intervention ->
                            AgendaCard(intervention, technicianNames[intervention.technicianId], Modifier.fillMaxWidth()) {
                                onSelect(intervention.id)
                            }
                        }
                    }
                }
            }
        }
        item { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
private fun AgendaCard(intervention: Intervention, technician: String?, modifier: Modifier, onClick: () -> Unit) {
    val tone = intervention.status.tone()
    val start = intervention.scheduledAt.atZone(DOUALA)
    val end = start.plus(Duration.ofMinutes(SLOT_MINUTES))
    val time = DateTimeFormatter.ofPattern("HH:mm")
    val shape = RoundedCornerShape(6.dp)
    Row(modifier.height(IntrinsicSize.Min).heightIn(min = 72.dp).clip(shape).clickable(onClick = onClick)) {
        Box(Modifier.width(4.dp).fillMaxHeight().background(tone))
        Column(
            Modifier.weight(1f).fillMaxHeight().background(tone.copy(alpha = 0.12f)).padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Icon(painterResource(R.drawable.ic_schedule), null, Modifier.size(12.dp), tint = MaterialTheme.colorScheme.onSurface)
                Text("${start.format(time)}-${end.format(time)}", fontSize = 11.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                if (technician != null) {
                    Text(technician, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Text(
                intervention.displayTitle,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                "${intervention.reference} · ${intervention.displayClient}",
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
