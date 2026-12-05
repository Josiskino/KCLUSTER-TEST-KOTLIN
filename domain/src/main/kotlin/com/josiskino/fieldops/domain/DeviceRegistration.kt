package com.josiskino.fieldops.domain

interface DeviceRegistration {
    suspend fun update(installationId: String, technicianId: String, token: String?): Boolean
}
