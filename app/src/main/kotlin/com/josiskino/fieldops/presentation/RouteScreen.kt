package com.josiskino.fieldops.presentation

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.josiskino.fieldops.R
import com.josiskino.fieldops.domain.Coordinates
import com.josiskino.fieldops.domain.DrivingRoute
import com.josiskino.fieldops.domain.Intervention

private enum class RoutePhase { PERMISSION, LOADING, READY, FAILED, OFFLINE }

/** Draws the driving route from the technician's position to the site inside the app. */
@Composable
internal fun RouteScreen(
    intervention: Intervention,
    online: Boolean,
    loadRoute: suspend (Coordinates) -> DrivingRoute?,
) {
    val context = LocalContext.current
    var phase by remember(intervention.id) {
        mutableStateOf(if (context.hasRouteLocation()) RoutePhase.LOADING else RoutePhase.PERMISSION)
    }
    var route by remember(intervention.id) { mutableStateOf<DrivingRoute?>(null) }
    var origin by remember(intervention.id) { mutableStateOf<Coordinates?>(null) }
    var attempt by remember(intervention.id) { mutableIntStateOf(0) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (context.hasRouteLocation()) {
            phase = RoutePhase.LOADING
            attempt++
        }
    }

    LaunchedEffect(intervention.id, attempt, online, phase == RoutePhase.PERMISSION) {
        if (phase == RoutePhase.PERMISSION) return@LaunchedEffect
        if (!online) {
            phase = RoutePhase.OFFLINE
            return@LaunchedEffect
        }
        phase = RoutePhase.LOADING
        val position = context.routeOrigin()
        origin = position
        val result = position?.let { loadRoute(it) }
        route = result
        phase = if (result == null) RoutePhase.FAILED else RoutePhase.READY
    }

    val destination = FieldMapPin(
        intervention.id, intervention.displayTitle, intervention.latitude, intervention.longitude,
        PinTone.valueOf(intervention.status.name),
    ) {}
    val you = stringResource(R.string.route_you)
    val pins = listOfNotNull(
        destination,
        origin?.let { FieldMapPin("origin", you, it.latitude, it.longitude, PinTone.TECHNICIAN) {} },
    )

    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f).fillMaxWidth()) {
            FieldMap(pins, online, route)
            if (phase == RoutePhase.LOADING) {
                Surface(
                    Modifier.align(Alignment.TopCenter).padding(12.dp),
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.surface,
                    shadowElevation = 2.dp,
                ) {
                    Row(
                        Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                        Text(stringResource(R.string.route_loading), style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
        Surface(color = MaterialTheme.colorScheme.surface, shadowElevation = 6.dp) {
            Column(
                Modifier.fillMaxWidth().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(intervention.displayTitle, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(
                    "${intervention.displayClient} · ${intervention.address}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                val current = route
                when (phase) {
                    RoutePhase.READY -> if (current != null) Text(
                        stringResource(
                            R.string.route_summary, current.distanceMeters / 1000.0,
                            ((current.durationSeconds + 59) / 60).toInt(),
                        ),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    RoutePhase.PERMISSION -> Text(stringResource(R.string.route_permission), style = MaterialTheme.typography.bodyMedium)
                    RoutePhase.FAILED -> Text(stringResource(R.string.route_failed), style = MaterialTheme.typography.bodyMedium)
                    RoutePhase.OFFLINE -> Text(stringResource(R.string.route_offline), style = MaterialTheme.typography.bodyMedium)
                    RoutePhase.LOADING -> Unit
                }
                when (phase) {
                    RoutePhase.PERMISSION -> Button(
                        onClick = {
                            permission.launch(arrayOf(
                                Manifest.permission.ACCESS_FINE_LOCATION,
                                Manifest.permission.ACCESS_COARSE_LOCATION,
                            ))
                        },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    ) { Text(stringResource(R.string.allow_location)) }
                    RoutePhase.FAILED -> Button(
                        onClick = { attempt++ },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    ) { Text(stringResource(R.string.route_retry)) }
                    else -> Unit
                }
                OutlinedButton(
                    onClick = { context.openNavigation(intervention.latitude, intervention.longitude) },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) { Text(stringResource(R.string.open_navigation)) }
            }
        }
    }
}
