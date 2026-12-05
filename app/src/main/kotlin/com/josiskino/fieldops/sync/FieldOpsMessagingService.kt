package com.josiskino.fieldops.sync

import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import com.josiskino.fieldops.R

class FieldOpsMessagingService : FirebaseMessagingService() {
    override fun onMessageReceived(message: RemoteMessage) {
        if (message.data["kind"] != "urgent") return
        val title = message.data["title"] ?: getString(R.string.urgent_channel)
        val body = message.data["body"] ?: getString(R.string.urgent_default_body)
        FieldOpsNotifications(this).urgent(title, body)
    }
}
