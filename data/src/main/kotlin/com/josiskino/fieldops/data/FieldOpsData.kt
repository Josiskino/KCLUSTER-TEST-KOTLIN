package com.josiskino.fieldops.data

import android.content.Context
import androidx.room.Room
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.josiskino.fieldops.data.local.DataStoreWorkspacePreferences
import com.josiskino.fieldops.data.local.DoualaSeed
import com.josiskino.fieldops.data.local.EvidenceFiles
import com.josiskino.fieldops.data.local.FieldOpsDatabase
import com.josiskino.fieldops.data.remote.HttpSyncGateway
import com.josiskino.fieldops.data.remote.GoogleRoutesClient
import com.josiskino.fieldops.data.remote.LocalDemoGateway
import com.josiskino.fieldops.data.remote.RoutingRepository
import com.josiskino.fieldops.domain.DeviceRegistration
import com.josiskino.fieldops.domain.OperationsRepository
import com.josiskino.fieldops.domain.RouteRepository
import com.josiskino.fieldops.domain.WorkspacePreferences
import java.time.Clock
import java.time.Instant
import org.json.JSONObject

class FieldOpsData(
    context: Context,
    scheduleSync: () -> Unit,
    serverUrl: String = "",
    mapsApiKey: String = "",
    certificateSha1: String? = null,
) {
    private val database = Room.databaseBuilder(
        context.applicationContext,
        FieldOpsDatabase::class.java,
        "fieldops.db",
    ).addMigrations(*FIELD_OPS_MIGRATIONS).build()

    private val files = EvidenceFiles(context.filesDir.resolve("intervention-evidence"))

    private val localGateway = LocalDemoGateway
    private val httpGateway = serverUrl.takeIf { it.isNotBlank() }?.let { HttpSyncGateway(it, files) }
    val routes: RouteRepository = RoutingRepository(
        database.operations(),
        httpGateway,
        mapsApiKey.takeIf { it.isNotBlank() }?.let { GoogleRoutesClient(it, context.packageName, certificateSha1) },
    )
    val deviceRegistration: DeviceRegistration = httpGateway ?: localGateway

    val operations: OperationsRepository = RoomOperationsRepository(
        database = database,
        gateway = httpGateway ?: localGateway,
        files = files,
        clock = Clock.systemUTC(),
        scheduleSync = scheduleSync,
    )
    val preferences: WorkspacePreferences = DataStoreWorkspacePreferences(context)
}

internal val FIELD_OPS_MIGRATIONS: Array<Migration>
    get() = arrayOf(OUTBOX_MIGRATION, EVIDENCE_MIGRATION, ASSIGNMENT_MIGRATION, ACCEPTANCE_MIGRATION, LEGACY_OWNER_MIGRATION, SEED_POSITION_MIGRATION, CREW_MIGRATION)

private val OUTBOX_MIGRATION = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("DROP INDEX IF EXISTS index_outbox_interventionId")
        db.execSQL("CREATE INDEX index_outbox_interventionId ON outbox(interventionId)")
    }
}

private val EVIDENCE_MIGRATION = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE intervention_evidence (
                interventionId TEXT NOT NULL PRIMARY KEY,
                beforePhotoId TEXT,
                afterPhotoId TEXT,
                observations TEXT NOT NULL,
                signatureId TEXT,
                signer TEXT,
                signedAt INTEGER
            )
            """.trimIndent(),
        )
    }
}

private val ASSIGNMENT_MIGRATION = object : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE outbox ADD COLUMN remoteTechnicianId TEXT")
        db.execSQL("ALTER TABLE outbox ADD COLUMN remoteUpdatedAt INTEGER")
    }
}

private val ACCEPTANCE_MIGRATION = object : Migration(4, 5) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE interventions ADD COLUMN acceptedAt INTEGER")
    }
}

private val LEGACY_OWNER_MIGRATION = object : Migration(5, 6) {
    override fun migrate(db: SupportSQLiteDatabase) {
        val updates = buildList {
            db.query(
                """
                SELECT outbox.id, outbox.payload, interventions.technicianId
                FROM outbox JOIN interventions ON outbox.interventionId = interventions.id
                WHERE outbox.type IN ('START', 'COMPLETE')
                """.trimIndent(),
            ).use { rows ->
                while (rows.moveToNext()) {
                    val payload = JSONObject(rows.getString(1))
                    if (!payload.has("previousTechnicianId")) {
                        payload.put("previousTechnicianId", rows.getString(2))
                        add(rows.getString(0) to payload.toString())
                    }
                }
            }
        }
        updates.forEach { (id, payload) ->
            db.execSQL("UPDATE outbox SET payload = ? WHERE id = ?", arrayOf(payload, id))
        }
    }
}

/** Moves seeded jobs off the diagonal line used by earlier versions. No column changes. */
private val SEED_POSITION_MIGRATION = object : Migration(6, 7) {
    override fun migrate(db: SupportSQLiteDatabase) {
        repeat(DoualaSeed.INTERVENTION_COUNT) { sequence ->
            val (latitude, longitude) = DoualaSeed.position(sequence)
            db.execSQL(
                "UPDATE interventions SET latitude = ?, longitude = ? WHERE id = ?",
                arrayOf<Any>(latitude, longitude, "job-${sequence + 1}"),
            )
        }
    }
}

/** Adds the second crew to databases that were already seeded. A fresh install seeds it directly. */
private val CREW_MIGRATION = object : Migration(7, 8) {
    override fun migrate(db: SupportSQLiteDatabase) {
        val seeded = db.query("SELECT 1 FROM technicians LIMIT 1").use { it.moveToFirst() }
        if (!seeded) return
        val crew = DoualaSeed.crew(Instant.now())
        crew.technicians.forEach {
            db.execSQL(
                "INSERT OR IGNORE INTO technicians (id, name, zone, latitude, longitude, lastActivityAt) VALUES (?, ?, ?, ?, ?, ?)",
                arrayOf<Any>(it.id, it.name, it.zone, it.latitude, it.longitude, it.lastActivityAt),
            )
        }
        crew.interventions.forEach {
            db.execSQL(
                """
                INSERT OR IGNORE INTO interventions (
                    id, reference, title, client, address, description, latitude, longitude, scheduledAt,
                    priority, status, technicianId, updatedAt, syncState, serverRevision
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 0)
                """.trimIndent(),
                arrayOf<Any>(
                    it.id, it.reference, it.title, it.client, it.address, it.description, it.latitude, it.longitude,
                    it.scheduledAt, it.priority, it.status, it.technicianId, it.updatedAt, it.syncState,
                ),
            )
        }
        crew.checklist.forEach {
            db.execSQL(
                "INSERT OR IGNORE INTO checklist (id, interventionId, label, checked) VALUES (?, ?, ?, ?)",
                arrayOf<Any>(it.id, it.interventionId, it.label, if (it.checked) 1 else 0),
            )
        }
    }
}
