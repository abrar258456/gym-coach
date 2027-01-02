package com.company.gymme.data.local

import android.app.Application
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.driver.AndroidSQLiteDriver
import androidx.sqlite.execSQL
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [35])
class MigrationTest {
    private val dbFile = ApplicationProvider.getApplicationContext<Application>().getDatabasePath("migration-test")

    @get:Rule
    val helper = MigrationTestHelper(
        instrumentation = InstrumentationRegistry.getInstrumentation(),
        file = dbFile,
        driver = AndroidSQLiteDriver(),
        databaseClass = GymDatabase::class,
    )

    private fun SQLiteConnection.int(sql: String): Int = prepare(sql).use { it.step(); it.getInt(0) }

    @Test fun migrate2To3KeepsProfile() {
        helper.createDatabase(2).apply {
            execSQL(
                "INSERT INTO profile (uid, name, sex, age, heightCm, weightKg, waistCm, goals, focusAreas, injuries, " +
                    "level, trainingDays, language, updatedAt, syncState) VALUES " +
                    "('u1', 'A', 'FEMALE', 28, 165, 60.5, 70, 'TONE', 'GLUTES', '', 'BEGINNER', " +
                    "'MONDAY,WEDNESDAY,FRIDAY', 'en', 1, 'SYNCED')",
            )
            close()
        }
        val db = helper.runMigrationsAndValidate(3, listOf(MIGRATION_2_3))
        assertThat(db.int("SELECT COUNT(*) FROM profile WHERE uid = 'u1' AND name = 'A'")).isEqualTo(1)
        assertThat(db.int("SELECT COUNT(*) FROM exercise")).isEqualTo(0)
        assertThat(db.int("SELECT COUNT(*) FROM library_meta")).isEqualTo(0)
        db.close()
    }

    @Test fun migrate3To4KeepsProfileAndExercises() {
        helper.createDatabase(3).apply {
            execSQL(
                "INSERT INTO profile (uid, name, sex, age, heightCm, weightKg, waistCm, goals, focusAreas, injuries, " +
                    "level, trainingDays, language, updatedAt, syncState) VALUES " +
                    "('u1', 'A', 'FEMALE', 28, 165, 60.5, 70, 'TONE', 'GLUTES', '', 'BEGINNER', " +
                    "'MONDAY,WEDNESDAY,FRIDAY', 'en', 1, 'SYNCED')",
            )
            execSQL("INSERT INTO exercise (id, equipment, json) VALUES ('squat', 'MACHINE', '{}')")
            close()
        }
        val db = helper.runMigrationsAndValidate(4, listOf(MIGRATION_3_4))
        assertThat(db.int("SELECT COUNT(*) FROM profile")).isEqualTo(1)
        assertThat(db.int("SELECT COUNT(*) FROM exercise")).isEqualTo(1)
        assertThat(db.int("SELECT COUNT(*) FROM workout_session")).isEqualTo(0)
        db.close()
    }

    @Test fun migrate4To5KeepsData() {
        helper.createDatabase(4).apply {
            execSQL(
                "INSERT INTO profile (uid, name, sex, age, heightCm, weightKg, waistCm, goals, focusAreas, injuries, " +
                    "level, trainingDays, language, updatedAt, syncState) VALUES " +
                    "('u1', 'A', 'FEMALE', 28, 165, 60.5, 70, 'TONE', 'GLUTES', '', 'BEGINNER', " +
                    "'MONDAY,WEDNESDAY,FRIDAY', 'en', 1, 'SYNCED')",
            )
            execSQL("INSERT INTO exercise (id, equipment, json) VALUES ('squat', 'MACHINE', '{}')")
            execSQL(
                "INSERT INTO workout_session (id, uid, planDayId, startedAt, finishedAt, updatedAt, syncState) " +
                    "VALUES ('s1', 'u1', NULL, 1, 9, 9, 'PENDING')",
            )
            execSQL(
                "INSERT INTO session_exercise (sessionId, slot, sortOrder, exerciseId, stopped) " +
                    "VALUES ('s1', 0, 0, 'squat', 0)",
            )
            close()
        }
        val db = helper.runMigrationsAndValidate(5, listOf(MIGRATION_4_5))
        assertThat(db.int("SELECT COUNT(*) FROM profile WHERE uid = 'u1' AND equipmentSet = 0 AND hasMats = 0 AND hasBench = 0 AND hasBands = 0 AND dumbbellsMaxKg IS NULL")).isEqualTo(1)
        assertThat(db.int("SELECT COUNT(*) FROM exercise")).isEqualTo(1)
        assertThat(db.int("SELECT COUNT(*) FROM workout_session")).isEqualTo(1)
        assertThat(db.int("SELECT COUNT(*) FROM session_exercise WHERE exerciseId = 'squat' AND targetSets IS NULL AND targetReps IS NULL AND restSec IS NULL")).isEqualTo(1)
        assertThat(db.int("SELECT COUNT(*) FROM plan")).isEqualTo(0)
        db.close()
    }

    @Test fun migrate5To6KeepsPlansAndCreatesGymMachine() {
        helper.createDatabase(5).apply {
            execSQL(
                "INSERT INTO plan (id, uid, blockNumber, startDate, endDate, status, source, archetype, " +
                    "inputsSignature, daysJson, coachNote, coachNoteKey, createdAt, updatedAt, syncState) VALUES " +
                    "('p1', 'u1', 1, NULL, NULL, 'PROPOSED', 'TEMPLATE', 'X', 'sig', '[]', NULL, NULL, 1, 1, 'PENDING')",
            )
            close()
        }
        val db = helper.runMigrationsAndValidate(6, listOf(MIGRATION_5_6))
        assertThat(db.int("SELECT COUNT(*) FROM plan WHERE id = 'p1'")).isEqualTo(1)
        assertThat(db.int("SELECT COUNT(*) FROM gym_machine")).isEqualTo(0)
        db.execSQL(
            "INSERT INTO gym_machine (id, uid, name, exerciseIdsJson, source, deleted, createdAt, updatedAt, syncState) " +
                "VALUES ('m1', 'u1', 'N', '[]', 'MANUAL', 0, 1, 1, 'PENDING')",
        )
        assertThat(db.int("SELECT COUNT(*) FROM gym_machine WHERE everSynced = 0")).isEqualTo(1)
        db.close()
    }

    @Test fun migrate6To7CreatesBodyMetricAndKeepsMachines() {
        helper.createDatabase(6).apply {
            execSQL(
                "INSERT INTO gym_machine (id, uid, name, exerciseIdsJson, source, deleted, everSynced, createdAt, updatedAt, syncState) " +
                    "VALUES ('m1', 'u1', 'N', '[]', 'MANUAL', 0, 1, 1, 1, 'SYNCED')",
            )
            close()
        }
        val db = helper.runMigrationsAndValidate(7, listOf(MIGRATION_6_7))
        assertThat(db.int("SELECT COUNT(*) FROM gym_machine WHERE id = 'm1'")).isEqualTo(1)
        assertThat(db.int("SELECT COUNT(*) FROM body_metric")).isEqualTo(0)
        db.execSQL(
            "INSERT INTO body_metric (uid, date, weightKg, waistCm, deleted, updatedAt, syncState) " +
                "VALUES ('u1', '2026-03-02', 70.5, NULL, 0, 1, 'PENDING')",
        )
        assertThat(db.int("SELECT COUNT(*) FROM body_metric WHERE waistCm IS NULL")).isEqualTo(1)
        db.close()
    }

    @Test fun migrate7To8AddsManualFinishAtAndDeleteQueue() {
        helper.createDatabase(7).apply {
            execSQL(
                "INSERT INTO workout_session (id, uid, planDayId, startedAt, finishedAt, updatedAt, syncState) " +
                    "VALUES ('s1', 'u1', NULL, 1, 9, 9, 'PENDING')",
            )
            close()
        }
        val db = helper.runMigrationsAndValidate(8, listOf(MIGRATION_7_8))
        assertThat(db.int("SELECT COUNT(*) FROM workout_session WHERE id = 's1' AND manualFinishAt IS NULL")).isEqualTo(1)
        assertThat(db.int("SELECT COUNT(*) FROM session_delete")).isEqualTo(0)
        db.execSQL("INSERT INTO session_delete (id, uid) VALUES ('s1', 'u1')")
        assertThat(db.int("SELECT COUNT(*) FROM session_delete WHERE uid = 'u1'")).isEqualTo(1)
        db.close()
    }

    @Test fun migrate8To9AddsSessionMinutesDefaultingTo60() {
        helper.createDatabase(8).apply {
            execSQL(
                "INSERT INTO profile (uid, name, sex, age, heightCm, goals, focusAreas, injuries, level, " +
                    "trainingDays, language, updatedAt, syncState) VALUES " +
                    "('u1', 'A', 'MALE', 30, 180, '', '', '', 'BEGINNER', 'MONDAY', 'en', 1, 'SYNCED')",
            )
            execSQL(
                "INSERT INTO onboarding_draft (uid, step, goals, focusAreas, injuries, injuriesAnswered, " +
                    "trainingDays, updatedAt) VALUES ('u2', 2, '', '', '', 0, 'MONDAY', 1)",
            )
            close()
        }
        val db = helper.runMigrationsAndValidate(9, listOf(MIGRATION_8_9))
        assertThat(db.int("SELECT sessionMinutes FROM profile WHERE uid = 'u1'")).isEqualTo(60)
        assertThat(db.int("SELECT sessionMinutes FROM onboarding_draft WHERE uid = 'u2'")).isEqualTo(60)
        db.close()
    }

    @Test fun migrate9To10AddsPlacesDefaultingToGymAndUnansweredHomeEquipment() {
        helper.createDatabase(9).apply {
            execSQL(
                "INSERT INTO profile (uid, name, sex, age, heightCm, goals, focusAreas, injuries, level, " +
                    "trainingDays, language, updatedAt, syncState, equipmentSet, hasMats) VALUES " +
                    "('u1', 'A', 'MALE', 30, 180, '', '', '', 'BEGINNER', 'MONDAY', 'en', 1, 'SYNCED', 1, 1)",
            )
            execSQL(
                "INSERT INTO workout_session (id, uid, planDayId, startedAt, finishedAt, updatedAt, syncState) " +
                    "VALUES ('s1', 'u1', NULL, 1, 9, 9, 'SYNCED')",
            )
            execSQL(
                "INSERT INTO plan (id, uid, blockNumber, status, source, archetype, inputsSignature, daysJson, " +
                    "createdAt, updatedAt, syncState) VALUES ('p1', 'u1', 1, 'ACTIVE', 'TEMPLATE', 'GENERAL', 'sig', " +
                    "'[{\"name\":\"Full body A\",\"warmup\":[],\"exercises\":[]}]', 1, 1, 'SYNCED')",
            )
            close()
        }
        val db = helper.runMigrationsAndValidate(10, listOf(MIGRATION_9_10))
        assertThat(db.int("SELECT COUNT(*) FROM profile WHERE uid = 'u1' AND defaultPlace = 'GYM'")).isEqualTo(1)
        assertThat(
            db.int(
                "SELECT COUNT(*) FROM profile WHERE homeDumbbellsMaxKg IS NULL AND homeHasMats IS NULL " +
                    "AND homeHasBench IS NULL AND homeHasBands IS NULL AND hasMats = 1",
            ),
        ).isEqualTo(1)
        assertThat(db.int("SELECT COUNT(*) FROM workout_session WHERE id = 's1' AND place = 'GYM'")).isEqualTo(1)
        assertThat(db.int("SELECT COUNT(*) FROM plan WHERE id = 'p1'")).isEqualTo(1)
        db.close()
    }

    @Test fun migrate10To11MakesOldPlansStageOne() {
        helper.createDatabase(10).apply {
            execSQL(
                "INSERT INTO plan (id, uid, blockNumber, status, source, archetype, inputsSignature, daysJson, " +
                    "createdAt, updatedAt, syncState) VALUES ('p1', 'u1', 2, 'ACTIVE', 'TEMPLATE', 'GENERAL', 'sig', " +
                    "'[{\"name\":\"Full body A\",\"warmup\":[],\"exercises\":[]}]', 1, 1, 'SYNCED')",
            )
            close()
        }
        val db = helper.runMigrationsAndValidate(11, listOf(MIGRATION_10_11))
        assertThat(db.int("SELECT COUNT(*) FROM plan WHERE id = 'p1' AND blockNumber = 2 AND stage = 1")).isEqualTo(1)
        db.close()
    }

    @Test fun migrate11To12KeepsMeasuresAndAddsTheNewOnesEmpty() {
        helper.createDatabase(11).apply {
            execSQL(
                "INSERT INTO body_metric (uid, date, weightKg, waistCm, deleted, updatedAt, syncState) " +
                    "VALUES ('u1', '2026-12-01', 72.5, 80, 0, 1, 'SYNCED')",
            )
            close()
        }
        val db = helper.runMigrationsAndValidate(12, listOf(MIGRATION_11_12))
        assertThat(
            db.int(
                "SELECT COUNT(*) FROM body_metric WHERE weightKg = 72.5 AND waistCm = 80 AND thighCm IS NULL " +
                    "AND hipsCm IS NULL AND chestCm IS NULL AND armCm IS NULL AND calfCm IS NULL",
            ),
        ).isEqualTo(1)
        db.close()
    }

    @Test fun migrate12To13AddsEmptyGroupTables() {
        helper.createDatabase(12).apply {
            execSQL("INSERT INTO body_metric (uid, date, weightKg, waistCm, deleted, updatedAt, syncState) VALUES ('u1', '2026-12-01', 72.5, 80, 0, 1, 'SYNCED')")
            close()
        }
        val db = helper.runMigrationsAndValidate(13, listOf(MIGRATION_12_13))
        assertThat(db.int("SELECT COUNT(*) FROM body_metric")).isEqualTo(1)
        listOf("training_group", "group_card", "group_activity").forEach { assertThat(db.int("SELECT COUNT(*) FROM $it")).isEqualTo(0) }
        db.close()
    }
}
