package com.josiskino.fieldops.presentation

import androidx.compose.foundation.Canvas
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
import com.google.maps.android.compose.rememberCameraPositionState
import com.google.maps.android.compose.rememberUpdatedMarkerState
import com.josiskino.fieldops.BuildConfig
import com.josiskino.fieldops.R
import com.josiskino.fieldops.domain.Intervention
import com.josiskino.fieldops.domain.InterventionStatus
import kotlinx.coroutines.delay

@Composable
internal fun InterventionsMap(items: List<Intervention>, online: Boolean, onSelect: (String) -> Unit) {
    if (items.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(stringResource(R.string.empty_interventions))
        }
        return
    }
    if (online && BuildConfig.GOOGLE_MAPS_CONFIGURED) {
        OnlineMap(items, onSelect)
    } else {
        OfflineMap(items, onSelect)
    }
}

@Composable
private fun OnlineMap(items: List<Intervention>, onSelect: (String) -> Unit) {
    val context = LocalContext.current
    val style = remember(context) { MapStyleOptions.loadRawResourceStyle(context, R.raw.field_ops_map_style) }
    val points = items.map { LatLng(it.latitude, it.longitude) }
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
        OfflineMap(items, onSelect)
        return
    }
    GoogleMap(
        modifier = Modifier.fillMaxSize(),
        cameraPositionState = camera,
        properties = MapProperties(mapStyleOptions = style, isIndoorEnabled = false),
        uiSettings = MapUiSettings(mapToolbarEnabled = false),
        onMapLoaded = { loaded = true },
    ) {
        items.forEach { intervention ->
            key(intervention.id) {
                val point = LatLng(intervention.latitude, intervention.longitude)
                val marker = rememberUpdatedMarkerState(position = point)
                val hue = when (intervention.status) {
                    InterventionStatus.SCHEDULED -> BitmapDescriptorFactory.HUE_VIOLET
                    InterventionStatus.IN_PROGRESS -> BitmapDescriptorFactory.HUE_ORANGE
                    InterventionStatus.COMPLETED -> BitmapDescriptorFactory.HUE_GREEN
                    InterventionStatus.CANCELLED -> BitmapDescriptorFactory.HUE_RED
                }
                val icon = remember(hue) { BitmapDescriptorFactory.defaultMarker(hue) }
                Marker(
                    state = marker,
                    title = intervention.title,
                    icon = icon,
                    onClick = { onSelect(intervention.id); true },
                )
            }
        }
    }
}

@Composable
private fun OfflineMap(items: List<Intervention>, onSelect: (String) -> Unit) {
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
        items.forEach { intervention ->
            val x = ((intervention.longitude - west) / (east - west)).toFloat()
            val y = ((north - intervention.latitude) / (north - south)).toFloat()
            IconButton(
                onClick = { onSelect(intervention.id) },
                modifier = Modifier.offset(x = (maxWidth - 48.dp) * x, y = (maxHeight - 48.dp) * y).size(48.dp),
            ) {
                Icon(
                    Icons.Default.LocationOn,
                    intervention.title,
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}
