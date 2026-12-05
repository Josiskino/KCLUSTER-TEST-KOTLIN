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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.josiskino.fieldops.R
import com.josiskino.fieldops.domain.Intervention
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker

@Composable
internal fun InterventionsMap(items: List<Intervention>, online: Boolean, onSelect: (String) -> Unit) {
    if (items.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(stringResource(R.string.empty_interventions))
        }
        return
    }
    if (online) {
        OnlineMap(items, onSelect)
    } else {
        OfflineMap(items, onSelect)
    }
}

@Composable
private fun OnlineMap(items: List<Intervention>, onSelect: (String) -> Unit) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val map = remember(context) {
        val configuration = Configuration.getInstance()
        configuration.userAgentValue = context.packageName + "/1.0"
        configuration.osmdroidBasePath = context.cacheDir.resolve("osmdroid")
        configuration.osmdroidTileCache = configuration.osmdroidBasePath.resolve("tiles")
        MapView(context).apply {
            setTileSource(TileSourceFactory.MAPNIK)
            setMultiTouchControls(true)
        }
    }
    DisposableEffect(lifecycle, map) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> map.onResume()
                Lifecycle.Event.ON_PAUSE -> map.onPause()
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) map.onPause()
            map.onDetach()
        }
    }

    Box(Modifier.fillMaxSize()) {
        AndroidView(
            factory = { map },
            modifier = Modifier.fillMaxSize(),
            update = { view ->
                val ids = items.map { it.id }
                if (view.tag != ids) {
                    view.tag = ids
                    val range = items.maxOf { it.latitude } - items.minOf { it.latitude }
                    view.controller.setZoom(if (range < 0.012) 15.0 else 12.0)
                    view.controller.setCenter(
                        GeoPoint(items.map { it.latitude }.average(), items.map { it.longitude }.average()),
                    )
                }
                view.overlays.removeAll { it is Marker }
                items.forEach { intervention ->
                    view.overlays.add(Marker(view).apply {
                        position = GeoPoint(intervention.latitude, intervention.longitude)
                        title = intervention.title
                        setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                        setOnMarkerClickListener { _, _ -> onSelect(intervention.id); true }
                    })
                }
                view.invalidate()
            },
        )
        Attribution(stringResource(R.string.map_attribution), Modifier.align(Alignment.BottomEnd))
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

@Composable
private fun Attribution(label: String, modifier: Modifier) {
    Surface(color = MaterialTheme.colorScheme.surface, modifier = modifier) {
        Text(label, Modifier.padding(4.dp), style = MaterialTheme.typography.labelSmall)
    }
}
