package com.josiskino.fieldops.data.local

import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.josiskino.fieldops.data.FIELD_OPS_MIGRATIONS
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
class FieldOpsMigrationTest {
    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        FieldOpsDatabase::class.java,
    )

    @Test
    fun migratesVersionOneDataToTheCurrentSchema() = runTest {
        helper.createDatabase(DB_NAME, 1).use { db ->
            db.execSQL(
                """
                INSERT INTO interventions VALUES (
                    'job-1', 'INT-2041', 'Inverter maintenance', 'City clinic', 'Bonapriso', 'Inspect',
                    4.02, 9.70, 1000, 'HIGH', 'IN_PROGRESS', 'tech-1', 2000, 'PENDING', 3, NULL, NULL
                )
                """.trimIndent(),
            )
            db.execSQL("INSERT INTO technicians VALUES ('tech-1', 'Paul N.', 'Bonapriso', 4.02, 9.70, 1000)")
            db.execSQL("INSERT INTO checklist VALUES ('job-1-0', 'job-1', 'Confirm site access', 1)")
            db.execSQL(
                """
                INSERT INTO outbox VALUES (
                    'op-start', 'job-1', 'START', '{"id":"job-1","status":"IN_PROGRESS","updatedAt":2000}',
                    3, 'SCHEDULED', 2000, 1, 'network', NULL, NULL
                )
                """.trimIndent(),
            )
            db.execSQL(
                """
                INSERT INTO outbox VALUES (
                    'op-reassign', 'job-5', 'REASSIGN',
                    '{"id":"job-5","status":"SCHEDULED","technicianId":"tech-2"}',
                    3, 'SCHEDULED', 2500, 0, NULL, NULL, NULL
                )
                """.trimIndent(),
            )
        }

        helper.runMigrationsAndValidate(DB_NAME, 8, true, *FIELD_OPS_MIGRATIONS).use { db ->
            db.query("SELECT payload FROM outbox WHERE id = 'op-start'").use { rows ->
                assertTrue(rows.moveToFirst())
                val payload = JSONObject(rows.getString(0))
                assertEquals("tech-1", payload.getString("previousTechnicianId"))
                assertEquals("IN_PROGRESS", payload.getString("status"))
            }
            db.query("SELECT payload FROM outbox WHERE id = 'op-reassign'").use { rows ->
                assertTrue(rows.moveToFirst())
                assertFalse(JSONObject(rows.getString(0)).has("previousTechnicianId"))
            }
            db.query("SELECT acceptedAt, serverRevision FROM interventions WHERE id = 'job-1'").use { rows ->
                assertTrue(rows.moveToFirst())
                assertTrue(rows.isNull(0))
                assertEquals(3, rows.getLong(1))
            }
            db.query("SELECT remoteTechnicianId, remoteUpdatedAt FROM outbox WHERE id = 'op-start'").use { rows ->
                assertTrue(rows.moveToFirst())
                assertTrue(rows.isNull(0))
                assertTrue(rows.isNull(1))
            }
            db.query("SELECT COUNT(*) FROM intervention_evidence").use { rows ->
                assertTrue(rows.moveToFirst())
                assertEquals(0, rows.getInt(0))
            }
        }
    }

    @Test
    fun keepsAnExistingOwnerWhenMigratingFromVersionFive() = runTest {
        helper.createDatabase(DB_NAME, 5).use { db ->
            db.execSQL(
                """
                INSERT INTO outbox VALUES (
                    'op-complete', 'job-1', 'COMPLETE',
                    '{"id":"job-1","status":"COMPLETED","previousTechnicianId":"tech-4"}',
                    1, 'IN_PROGRESS', 2000, 0, NULL, NULL, NULL, NULL, NULL
                )
                """.trimIndent(),
            )
            db.execSQL(
                """
                INSERT INTO interventions VALUES (
                    'job-1', 'INT-2041', 'Inverter maintenance', 'City clinic', 'Bonapriso', 'Inspect',
                    4.02, 9.70, 1000, 'HIGH', 'COMPLETED', 'tech-1', 2000, 'PENDING', 1, NULL, NULL, NULL
                )
                """.trimIndent(),
            )
        }

        helper.runMigrationsAndValidate(DB_NAME, 8, true, *FIELD_OPS_MIGRATIONS).use { db ->
            db.query("SELECT payload FROM outbox WHERE id = 'op-complete'").use { rows ->
                assertTrue(rows.moveToFirst())
                assertEquals("tech-4", JSONObject(rows.getString(0)).getString("previousTechnicianId"))
            }
        }
    }

    @Test
    fun scattersSeededJobsAwayFromTheOldDiagonal() = runTest {
        helper.createDatabase(DB_NAME, 6).use { db ->
            db.execSQL(
                """
                INSERT INTO interventions VALUES (
                    'job-2', 'INT-2042', 'Network outage inspection', 'District hospital', 'Bonapriso', 'Inspect',
                    4.0256, 9.7073, 1000, 'URGENT', 'IN_PROGRESS', 'tech-1', 2000, 'SYNCED', 0, NULL, NULL, NULL
                )
                """.trimIndent(),
            )
        }

        helper.runMigrationsAndValidate(DB_NAME, 8, true, *FIELD_OPS_MIGRATIONS).use { db ->
            db.query("SELECT latitude, longitude, status FROM interventions WHERE id = 'job-2'").use { rows ->
                assertTrue(rows.moveToFirst())
                val (latitude, longitude) = DoualaSeed.position(1)
                assertEquals(latitude, rows.getDouble(0), 1e-9)
                assertEquals(longitude, rows.getDouble(1), 1e-9)
                assertEquals("IN_PROGRESS", rows.getString(2))
            }
        }
    }

    @Test
    fun addsTheSecondCrewToASeededDatabase() = runTest {
        helper.createDatabase(DB_NAME, 7).use { db ->
            db.execSQL("INSERT INTO technicians VALUES ('tech-1', 'Paul N.', 'Bonapriso', 4.02, 9.70, 1000)")
        }

        helper.runMigrationsAndValidate(DB_NAME, 8, true, *FIELD_OPS_MIGRATIONS).use { db ->
            db.query("SELECT COUNT(*) FROM technicians").use { rows ->
                assertTrue(rows.moveToFirst())
                assertEquals(7, rows.getInt(0))
            }
            db.query("SELECT COUNT(*) FROM interventions WHERE technicianId = 'tech-12'").use { rows ->
                assertTrue(rows.moveToFirst())
                assertEquals(2, rows.getInt(0))
            }
            db.query("SELECT COUNT(*) FROM checklist WHERE interventionId = 'job-36'").use { rows ->
                assertTrue(rows.moveToFirst())
                assertEquals(3, rows.getInt(0))
            }
        }
    }

    @Test
    fun leavesAnUnseededDatabaseEmpty() = runTest {
        helper.createDatabase(DB_NAME, 7).close()

        helper.runMigrationsAndValidate(DB_NAME, 8, true, *FIELD_OPS_MIGRATIONS).use { db ->
            db.query("SELECT COUNT(*) FROM technicians").use { rows ->
                assertTrue(rows.moveToFirst())
                assertEquals(0, rows.getInt(0))
            }
        }
    }

    @Test
    fun opensTheMigratedDatabaseWithRoom() = runTest {
        helper.createDatabase(DB_NAME, 1).close()
        val database = Room.databaseBuilder(
            ApplicationProvider.getApplicationContext(),
            FieldOpsDatabase::class.java,
            DB_NAME,
        ).addMigrations(*FIELD_OPS_MIGRATIONS).allowMainThreadQueries().build()
        try {
            val dao = database.operations()
            assertFalse(dao.hasSeed())
            assertNull(dao.intervention("job-1"))
        } finally {
            database.close()
        }
    }

    private companion object {
        const val DB_NAME = "migration-test.db"
    }
}
