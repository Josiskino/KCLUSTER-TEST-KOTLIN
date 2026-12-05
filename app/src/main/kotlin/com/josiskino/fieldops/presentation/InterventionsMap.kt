package com.josiskino.fieldops.presentation

import androidx.compose.foundation.Canvas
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
import com.google.android.gms.maps.model.BitmapDescriptorFactory
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.LatLngBounds
import com.google.android.gms.maps.model.MapStyleOptions
import com.google.maps.android.compose.GoogleMap
import com.google.maps.android.compose.MapProperties
import com.google.maps.android.compose.MapUiSettings
import com.google.maps.android.compose.Marker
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
    val onSelect: () -> Unit,
)

internal enum class PinTone(val hue: Float) {
    SCHEDULED(BitmapDescriptorFactory.HUE_VIOLET),
    IN_PROGRESS(BitmapDescriptorFactory.HUE_ORANGE),
    COMPLETED(BitmapDescriptorFactory.HUE_GREEN),
    CANCELLED(BitmapDescriptorFactory.HUE_RED),
    OVERDUE(BitmapDescriptorFactory.HUE_RED),
    TECHNICIAN(BitmapDescriptorFactory.HUE_AZURE),
}

@Composable
internal fun InterventionsMap(
    items: List<Intervention>,
    online: Boolean,
    route: DrivingRoute?,
    onSelect: (String) -> Unit,
) {
    val pins = items.map { job ->
        FieldMapPin(job.id, job.title, job.latitude, job.longitude, PinTone.valueOf(job.status.name)) { onSelect(job.id) }
    }
    FieldMap(pins, online, route)
}

@Composable
internal fun FieldMap(items: List<FieldMapPin>, online: Boolean, route: DrivingRoute? = null) {
    if (items.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(stringResource(R.string.empty_interventions))
        }
        return
    }
    if (online && BuildConfig.GOOGLE_MAPS_CONFIGURED) {
        OnlineMap(items, route)
    } else {
        OfflineMap(items)
    }
}

@Composable
private fun OnlineMap(items: List<FieldMapPin>, route: DrivingRoute?) {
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
                camera.move(CameraUpdateFactory.newLatLngBounds(bounds, 96))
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
        items.forEach { pin ->
            key(pin.id) {
                val marker = rememberUpdatedMarkerState(position = LatLng(pin.latitude, pin.longitude))
                if (pin.count != null) {
                    MarkerComposable(
                        pin.count, pin.tone,
                        state = marker,
                        title = pin.label,
                        onClick = { pin.onSelect(); true },
                    ) {
                        ZonePin(pin)
                    }
                } else {
                    val icon = remember(pin.tone) { BitmapDescriptorFactory.defaultMarker(pin.tone.hue) }
                    Marker(
                        state = marker,
                        title = pin.label,
                        icon = icon,
                        onClick = { pin.onSelect(); true },
                    )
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
                    Icon(
                        Icons.Default.LocationOn,
                        pin.label,
                        tint = if (pin.tone == PinTone.OVERDUE) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                    )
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
    Surface(
        shape = CircleShape,
        color = if (danger) colors.error else colors.primary,
        contentColor = if (danger) colors.onError else colors.onPrimary,
        modifier = Modifier.size(38.dp),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(pin.count.toString(), style = MaterialTheme.typography.labelLarge)
        }
    }
}
