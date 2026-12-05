package com.josiskino.fieldops.sync

import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import com.josiskino.fieldops.R
import org.koin.core.context.GlobalContext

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
        val title = data["title"] ?: getString(if (kind == "urgent") R.string.urgent_channel else R.string.assignment_withdrawn)
        val body = data["body"] ?: getString(if (kind == "urgent") R.string.urgent_default_body else R.string.assignment_removed)
        FieldOpsNotifications(this).assignment(data["id"] ?: message.messageId, kind == "urgent", title, body, id, owner)
    }
}
