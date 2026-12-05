package com.josiskino.fieldops.data.remote

import com.josiskino.fieldops.data.local.OperationsDao
import com.josiskino.fieldops.domain.Coordinates
import com.josiskino.fieldops.domain.DrivingRoute
import com.josiskino.fieldops.domain.RouteRepository

/** Prefers the shared server's route proxy and falls back to the Routes API with the app key. */
internal class RoutingRepository(
    private val dao: OperationsDao,
    private val server: RouteRepository?,
    private val google: GoogleRoutesClient?,
) : RouteRepository {
    override suspend fun drivingRoute(interventionId: String, origin: Coordinates): DrivingRoute? {
        server?.drivingRoute(interventionId, origin)?.let { return it }
        val client = google ?: return null
        val destination = dao.intervention(interventionId) ?: return null
        return client.route(origin, Coordinates(destination.latitude, destination.longitude))
    }
}
