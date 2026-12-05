package com.josiskino.fieldops.presentation

import android.Manifest
import android.content.ActivityNotFoundException
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.content.Intent
import androidx.core.net.toUri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.josiskino.fieldops.BuildConfig
import com.josiskino.fieldops.R
import com.josiskino.fieldops.domain.Coordinates
import com.josiskino.fieldops.domain.DrivingRoute
import com.josiskino.fieldops.domain.Intervention
import com.josiskino.fieldops.domain.InterventionStatus
import com.josiskino.fieldops.domain.SyncState
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun MapInterventionSheet(
    intervention: Intervention,
    online: Boolean,
    canStart: Boolean,
    onDismiss: () -> Unit,
    onOpen: () -> Unit,
    onStart: () -> Unit,
    loadRoute: suspend (Coordinates) -> DrivingRoute?,
    onRoute: (DrivingRoute) -> Unit,
) {
    val context = LocalContext.current
    var routeFailed by remember(intervention.id) { mutableStateOf(false) }
    var routeLoading by remember(intervention.id) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    fun findRoute() {
        scope.launch {
            routeLoading = true
            val route = context.routeOrigin()?.let { loadRoute(it) }
            routeLoading = false
            if (route == null || route.points.size < 2) routeFailed = true else onRoute(route)
        }
    }
    val location = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (context.hasRouteLocation()) findRoute() else routeFailed = true
    }
    val slot = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)
        .withLocale(LocalConfiguration.current.locales[0]).withZone(ZoneId.of("Africa/Douala"))
        .format(intervention.scheduledAt)
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = MaterialTheme.colorScheme.surface) {
        Column(
            Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("$slot · ${intervention.reference}", style = MaterialTheme.typography.labelLarge)
            Text(intervention.displayTitle, style = MaterialTheme.typography.headlineSmall)
            Text("${intervention.displayClient} · ${intervention.address}", style = MaterialTheme.typography.bodyMedium)
            InterventionBadges(intervention)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (canStart && BuildConfig.SYNC_SERVER_URL.isNotBlank() && BuildConfig.GOOGLE_MAPS_CONFIGURED) {
                    Button(
                        enabled = online && !routeLoading,
                        onClick = {
                            routeFailed = false
                            if (context.hasRouteLocation()) findRoute() else location.launch(arrayOf(
                                Manifest.permission.ACCESS_FINE_LOCATION,
                                Manifest.permission.ACCESS_COARSE_LOCATION,
                            ))
                        },
                    ) {
                        Text(stringResource(if (routeLoading) R.string.route_loading else R.string.plot_route))
                    }
                }
                OutlinedButton(
                    enabled = online,
                    onClick = {
                        val destination = "${intervention.latitude},${intervention.longitude}"
                        val url = "https://www.google.com/maps/dir/?api=1&destination=$destination&travelmode=driving"
                        try {
                            context.startActivity(Intent(Intent.ACTION_VIEW, url.toUri()))
                        } catch (_: ActivityNotFoundException) {
                            routeFailed = true
                        }
                    },
                ) {
                    Text(stringResource(R.string.open_google_directions))
                }
                Button(onClick = onOpen) { Text(stringResource(R.string.view_intervention)) }
            }
            if (canStart && intervention.status == InterventionStatus.SCHEDULED && intervention.syncState != SyncState.ERROR) {
                Button(onClick = onStart, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.start)) }
            }
            if (!online || routeFailed) {
                Text(stringResource(R.string.directions_unavailable), style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}
