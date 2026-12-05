package com.josiskino.fieldops.data

import android.content.Context
import androidx.room.Room
import com.josiskino.fieldops.data.local.DataStoreWorkspacePreferences
import com.josiskino.fieldops.data.local.FieldOpsDatabase
import com.josiskino.fieldops.data.remote.HttpSyncGateway
import com.josiskino.fieldops.data.remote.LocalDemoGateway
import com.josiskino.fieldops.domain.OperationsRepository
import com.josiskino.fieldops.domain.WorkspacePreferences
import java.time.Clock

class FieldOpsData(
    context: Context,
    scheduleSync: () -> Unit,
    serverUrl: String = "",
) {
    private val database = Room.databaseBuilder(
        context.applicationContext,
        FieldOpsDatabase::class.java,
        "fieldops.db",
    ).build()

    val operations: OperationsRepository = RoomOperationsRepository(
        database = database,
        gateway = if (serverUrl.isBlank()) LocalDemoGateway else HttpSyncGateway(serverUrl),
        clock = Clock.systemUTC(),
        scheduleSync = scheduleSync,
    )
    val preferences: WorkspacePreferences = DataStoreWorkspacePreferences(context)
}
