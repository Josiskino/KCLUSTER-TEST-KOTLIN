package com.josiskino.fieldops.domain

data class Coordinates(val latitude: Double, val longitude: Double)
data class DrivingRoute(val points: List<Coordinates>, val distanceMeters: Int, val durationSeconds: Long)

interface RouteRepository {
    suspend fun drivingRoute(interventionId: String, origin: Coordinates): DrivingRoute?
}
