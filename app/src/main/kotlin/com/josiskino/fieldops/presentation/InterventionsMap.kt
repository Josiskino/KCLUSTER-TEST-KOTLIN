package com.josiskino.fieldops.presentation

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import com.google.maps.android.compose.Circle
import com.google.maps.android.compose.GoogleMapComposable
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import com.josiskino.fieldops.domain.InterventionStatus
import com.josiskino.fieldops.domain.Priority
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.LatLngBounds
import com.google.android.gms.maps.model.MapStyleOptions
import com.google.maps.android.compose.GoogleMap
import com.google.maps.android.compose.MapProperties
import com.google.maps.android.compose.MapUiSettings
import com.google.maps.android.compose.MarkerComposable
import com.google.maps.android.compose.Polyline
import com.google.maps.android.compose.rememberCameraPositionState
import com.google.maps.android.compose.rememberUpdatedMarkerState
import com.josiskino.fieldops.BuildConfig
import com.josiskino.fieldops.R
import com.josiskino.fieldops.domain.DrivingRoute
import com.josiskino.fieldops.domain.Intervention
import kotlinx.coroutines.delay

internal data class FieldMapPin(
    val id: String,
    val label: String,
    val latitude: Double,
    val longitude: Double,
    val tone: PinTone,
    val count: Int? = null,
    val urgent: Boolean = false,
    val alerts: Int = 0,
    val onSelect: () -> Unit,
)

internal enum class PinTone { SCHEDULED, IN_PROGRESS, COMPLETED, CANCELLED, OVERDUE, TECHNICIAN }

@Composable
internal fun PinTone.color(): Color = when (this) {
    PinTone.SCHEDULED -> InterventionStatus.SCHEDULED.tone()
    PinTone.IN_PROGRESS -> InterventionStatus.IN_PROGRESS.tone()
    PinTone.COMPLETED -> InterventionStatus.COMPLETED.tone()
    PinTone.CANCELLED -> InterventionStatus.CANCELLED.tone()
    PinTone.OVERDUE -> overdueTone()
    PinTone.TECHNICIAN -> MaterialTheme.colorScheme.onSurface
}

@Composable
internal fun InterventionsMap(
    items: List<Intervention>,
    online: Boolean,
    route: DrivingRoute?,
    onSelect: (String) -> Unit,
) {
    val pins = items.map { job ->
        FieldMapPin(
            job.id, seedText(job.title), job.latitude, job.longitude, PinTone.valueOf(job.status.name),
            urgent = job.priority == Priority.URGENT && job.status.isOpen(),
        ) { onSelect(job.id) }
    }
    Box(Modifier.fillMaxSize()) {
        FieldMap(pins, online, route)
        StatusLegend(Modifier.align(Alignment.TopStart).padding(12.dp))
    }
}

@Composable
internal fun FieldMap(items: List<FieldMapPin>, online: Boolean, route: DrivingRoute? = null, pulse: FieldMapPin? = null) {
    if (items.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(stringResource(R.string.empty_interventions))
        }
        return
    }
    if (online && BuildConfig.GOOGLE_MAPS_CONFIGURED) {
        OnlineMap(items, route, pulse)
    } else {
        OfflineMap(items)
    }
}

@Composable
private fun OnlineMap(items: List<FieldMapPin>, route: DrivingRoute?, pulse: FieldMapPin?) {
    val context = LocalContext.current
    val style = remember(context) { MapStyleOptions.loadRawResourceStyle(context, R.raw.field_ops_map_style) }
    val routePoints = route?.points.orEmpty().map { LatLng(it.latitude, it.longitude) }
    val points = routePoints.ifEmpty { items.map { LatLng(it.latitude, it.longitude) } }
    val routeColor = MaterialTheme.colorScheme.primary
    val camera = rememberCameraPositionState {
        position = CameraPosition.fromLatLngZoom(points.first(), 13f)
    }
    var loaded by remember { mutableStateOf(false) }
    var timedOut by remember { mutableStateOf(false) }
    LaunchedEffect(loaded) {
        if (!loaded) {
            delay(8_000)
            timedOut = true
        }
    }
    LaunchedEffect(loaded, points) {
        if (loaded) {
            if (points.distinct().size == 1) {
                camera.move(CameraUpdateFactory.newLatLngZoom(points.first(), 15f))
            } else {
                val bounds = LatLngBounds.builder().apply { points.forEach(::include) }.build()
                camera.move(CameraUpdateFactory.newLatLngBounds(bounds, 180))
            }
        }
    }

    if (timedOut) {
        OfflineMap(items)
        return
    }
    GoogleMap(
        modifier = Modifier.fillMaxSize(),
        cameraPositionState = camera,
        properties = MapProperties(mapStyleOptions = style, isIndoorEnabled = false),
        uiSettings = MapUiSettings(mapToolbarEnabled = false),
        onMapLoaded = { loaded = true },
    ) {
        if (routePoints.isNotEmpty()) Polyline(points = routePoints, color = routeColor, width = 12f)
        if (pulse != null) RadarPulse(LatLng(pulse.latitude, pulse.longitude), routeColor)
        items.forEach { pin ->
            key(pin.id) {
                val marker = rememberUpdatedMarkerState(position = LatLng(pin.latitude, pin.longitude))
                if (pin.count != null) {
                    MarkerComposable(
                        pin.count, pin.tone, pin.alerts,
                        state = marker,
                        title = pin.label,
                        onClick = { pin.onSelect(); true },
                    ) {
                        ZonePin(pin)
                    }
                } else {
                    MarkerComposable(
                        pin.tone, pin.urgent,
                        state = marker,
                        title = pin.label,
                        anchor = if (pin.tone == PinTone.TECHNICIAN) Offset(0.5f, 0.5f) else Offset(0.5f, 1f),
                        onClick = { pin.onSelect(); true },
                    ) {
                        StatusMarker(pin)
                    }
                }
            }
        }
    }
}

@Composable
private fun OfflineMap(items: List<FieldMapPin>) {
    val grid = MaterialTheme.colorScheme.outlineVariant
    val background = MaterialTheme.colorScheme.surfaceContainer
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val north = items.maxOf { it.latitude } + 0.0015
        val south = items.minOf { it.latitude } - 0.0015
        val east = items.maxOf { it.longitude } + 0.0015
        val west = items.minOf { it.longitude } - 0.0015
        Canvas(Modifier.fillMaxSize()) {
            drawRect(background)
            for (index in 1..6) {
                val x = size.width * index / 7
                val y = size.height * index / 7
                drawLine(grid, Offset(x, 0f), Offset(x, size.height))
                drawLine(grid, Offset(0f, y), Offset(size.width, y))
            }
        }
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(stringResource(R.string.douala), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.offline_map), style = MaterialTheme.typography.bodySmall)
        }
        items.forEach { pin ->
            val x = ((pin.longitude - west) / (east - west)).toFloat()
            val y = ((north - pin.latitude) / (north - south)).toFloat()
            IconButton(
                onClick = pin.onSelect,
                modifier = Modifier.offset(x = (maxWidth - 48.dp) * x, y = (maxHeight - 48.dp) * y).size(48.dp),
            ) {
                if (pin.count == null) {
                    StatusMarker(pin)
                } else {
                    ZonePin(pin)
                }
            }
        }
    }
}

@Composable
private fun ZonePin(pin: FieldMapPin) {
    val colors = MaterialTheme.colorScheme
    val danger = pin.tone == PinTone.OVERDUE
    Box(Modifier.size(48.dp)) {
        Surface(
            shape = CircleShape,
            color = if (danger) colors.error else colors.surface,
            contentColor = if (danger) colors.onError else colors.onSurface,
            border = if (danger) null else BorderStroke(2.dp, colors.primary),
            shadowElevation = 2.dp,
            modifier = Modifier.align(Alignment.BottomStart).size(40.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(pin.count.toString(), style = MaterialTheme.typography.labelLarge)
            }
        }
        if (pin.alerts > 0) {
            Surface(
                shape = CircleShape,
                color = colors.error,
                contentColor = colors.onError,
                modifier = Modifier.align(Alignment.TopEnd).size(20.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(pin.alerts.toString(), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun StatusMarker(pin: FieldMapPin) {
    if (pin.tone == PinTone.TECHNICIAN) {
        // People are shown as initials so they never look like a mission pin.
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(2.dp, MaterialTheme.colorScheme.onSurface),
            shadowElevation = 3.dp,
            modifier = Modifier.size(40.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                val initials = pin.label.split(' ', '.').filter { it.isNotBlank() }.take(2)
                    .joinToString("") { it.take(1).uppercase() }
                Text(initials, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
            }
        }
        return
    }
    val tone = pin.tone.color()
    Box(Modifier.size(44.dp), contentAlignment = Alignment.TopCenter) {
        Icon(Icons.Default.LocationOn, contentDescription = pin.label, tint = tone, modifier = Modifier.size(44.dp))
        Box(
            Modifier.padding(top = 9.dp).size(14.dp).background(MaterialTheme.colorScheme.surface, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (pin.urgent) {
                Text("!", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Black)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StatusLegend(modifier: Modifier = Modifier) {
    Surface(modifier, shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f), shadowElevation = 2.dp) {
        FlowRow(
            Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            listOf(InterventionStatus.SCHEDULED, InterventionStatus.IN_PROGRESS, InterventionStatus.COMPLETED).forEach { status ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Box(Modifier.size(10.dp).background(status.tone(), CircleShape))
                    Text(stringResource(status.label()), style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}

/**
 * Radar rings behind a located technician: two quick pulses then a slow one, repeated.
 * Drawn as map circles so they keep animating, unlike a marker snapshot.
 */
@Composable
@GoogleMapComposable
private fun RadarPulse(center: LatLng, color: Color) {
    val rings = remember(center) { List(2) { Animatable(0f) } }
    LaunchedEffect(center) {
        val rhythm = listOf(650, 650, 1500)
        while (true) {
            for (duration in rhythm) {
                coroutineScope {
                    rings.forEachIndexed { index, ring ->
                        launch {
                            delay(index * duration / 3L)
                            ring.snapTo(0f)
                            ring.animateTo(1f, tween(duration, easing = LinearOutSlowInEasing))
                            ring.snapTo(0f)
                        }
                    }
                }
                delay(if (duration > 1000) 700L else 60L)
            }
        }
    }
    rings.forEach { ring ->
        val progress = ring.value
        if (progress > 0f) {
            Circle(
                center = center,
                radius = 30.0 + 330.0 * progress,
                fillColor = color.copy(alpha = 0.22f * (1f - progress)),
                strokeColor = color.copy(alpha = 0.55f * (1f - progress)),
                strokeWidth = 4f,
                zIndex = 0f,
            )
        }
    }
}
