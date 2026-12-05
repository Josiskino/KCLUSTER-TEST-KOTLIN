package com.josiskino.fieldops.sync

import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import com.josiskino.fieldops.R
import org.koin.core.context.GlobalContext
import com.josiskino.fieldops.domain.Intervention
import com.josiskino.fieldops.domain.OperationsRepository
import com.josiskino.fieldops.presentation.SeedText
import java.time.Duration
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull

class FieldOpsMessagingService : FirebaseMessagingService() {
    @Suppress("OVERRIDE_DEPRECATION")
    override fun onNewToken(token: String) {
        PushRegistrationWorker.schedule(this)
    }

    override fun onMessageReceived(message: RemoteMessage) {
        val data = message.data
        val kind = data["kind"]
        if (kind != "urgent" && kind != "withdrawal") return
        GlobalContext.get().get<SyncScheduler>().request()
        val id = data["interventionId"]?.takeIf(String::isDemoMissionId)
        val owner = data["technicianId"]
        val mission = id?.let(::localMission)
        val title = data["title"] ?: getString(if (kind == "urgent") R.string.urgent_title else R.string.assignment_withdrawn)
        val body = data["body"] ?: when {
            kind != "urgent" -> getString(R.string.assignment_removed)
            mission != null -> {
                val deadline = DateTimeFormatter.ofPattern("HH:mm")
                    .format(mission.scheduledAt.plus(Duration.ofMinutes(90)).atZone(ZoneId.of("Africa/Douala")))
                getString(
                    R.string.urgent_body, mission.reference, SeedText.localize(this, mission.title),
                    SeedText.localize(this, mission.client), mission.address, deadline,
                )
            }
            else -> getString(R.string.urgent_default_body)
        }
        FieldOpsNotifications(this).assignment(data["id"] ?: message.messageId, kind == "urgent", title, body, id, owner)
    }

    /** Reads the mission from Room so the alert names it; messages carry only identifiers. */
    private fun localMission(id: String): Intervention? = runBlocking {
        withTimeoutOrNull(2_000) {
            GlobalContext.get().get<OperationsRepository>().interventions.first().firstOrNull { it.id == id }
        }
    }
}
