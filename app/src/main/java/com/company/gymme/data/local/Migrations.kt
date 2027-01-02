package com.company.gymme.data.local

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

val MIGRATION_2_3: Migration = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS `exercise` (`id` TEXT NOT NULL, `equipment` TEXT NOT NULL, `json` TEXT NOT NULL, PRIMARY KEY(`id`))")
        db.execSQL("CREATE TABLE IF NOT EXISTS `library_meta` (`key` TEXT NOT NULL, `version` INTEGER NOT NULL, PRIMARY KEY(`key`))")
    }
}

val MIGRATION_3_4: Migration = object : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS `workout_session` (`id` TEXT NOT NULL, `uid` TEXT NOT NULL, `planDayId` TEXT, `startedAt` INTEGER NOT NULL, `finishedAt` INTEGER, `updatedAt` INTEGER NOT NULL, `syncState` TEXT NOT NULL, PRIMARY KEY(`id`))")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_workout_session_uid` ON `workout_session` (`uid`)")
        db.execSQL("CREATE TABLE IF NOT EXISTS `session_exercise` (`sessionId` TEXT NOT NULL, `slot` INTEGER NOT NULL, `sortOrder` INTEGER NOT NULL, `exerciseId` TEXT NOT NULL, `stopped` INTEGER NOT NULL, PRIMARY KEY(`sessionId`, `slot`), FOREIGN KEY(`sessionId`) REFERENCES `workout_session`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )")
        db.execSQL("CREATE TABLE IF NOT EXISTS `workout_set` (`id` TEXT NOT NULL, `sessionId` TEXT NOT NULL, `exerciseId` TEXT NOT NULL, `slot` INTEGER NOT NULL, `setNumber` INTEGER NOT NULL, `weightKg` REAL, `reps` INTEGER, `durationSec` INTEGER, `effort` TEXT NOT NULL, `loggedAt` INTEGER NOT NULL, PRIMARY KEY(`id`), FOREIGN KEY(`sessionId`) REFERENCES `workout_session`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_workout_set_sessionId` ON `workout_set` (`sessionId`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_workout_set_exerciseId` ON `workout_set` (`exerciseId`)")
    }
}

val MIGRATION_4_5: Migration = object : Migration(4, 5) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `profile` ADD COLUMN `equipmentSet` INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE `profile` ADD COLUMN `dumbbellsMaxKg` INTEGER")
        db.execSQL("ALTER TABLE `profile` ADD COLUMN `hasMats` INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE `profile` ADD COLUMN `hasBench` INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE `profile` ADD COLUMN `hasBands` INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE `session_exercise` ADD COLUMN `targetSets` INTEGER")
        db.execSQL("ALTER TABLE `session_exercise` ADD COLUMN `targetReps` TEXT")
        db.execSQL("ALTER TABLE `session_exercise` ADD COLUMN `restSec` INTEGER")
        db.execSQL("CREATE TABLE IF NOT EXISTS `plan` (`id` TEXT NOT NULL, `uid` TEXT NOT NULL, `blockNumber` INTEGER NOT NULL, `startDate` INTEGER, `endDate` INTEGER, `status` TEXT NOT NULL, `source` TEXT NOT NULL, `archetype` TEXT NOT NULL, `inputsSignature` TEXT NOT NULL, `daysJson` TEXT NOT NULL, `coachNote` TEXT, `coachNoteKey` TEXT, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, `syncState` TEXT NOT NULL, PRIMARY KEY(`id`))")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_plan_uid` ON `plan` (`uid`)")
    }
}

val MIGRATION_5_6: Migration = object : Migration(5, 6) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS `gym_machine` (`id` TEXT NOT NULL, `uid` TEXT NOT NULL, `name` TEXT NOT NULL, `exerciseIdsJson` TEXT NOT NULL, `source` TEXT NOT NULL, `confidence` REAL, `localPhotoPath` TEXT, `localStickerPath` TEXT, `photoUrl` TEXT, `stickerPhotoUrl` TEXT, `deleted` INTEGER NOT NULL, `everSynced` INTEGER NOT NULL DEFAULT 0, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, `syncState` TEXT NOT NULL, PRIMARY KEY(`id`))")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_gym_machine_uid` ON `gym_machine` (`uid`)")
    }
}

val MIGRATION_6_7: Migration = object : Migration(6, 7) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS `body_metric` (`uid` TEXT NOT NULL, `date` TEXT NOT NULL, `weightKg` REAL, `waistCm` INTEGER, `deleted` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, `syncState` TEXT NOT NULL, PRIMARY KEY(`uid`, `date`))")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_body_metric_uid` ON `body_metric` (`uid`)")
    }
}

val MIGRATION_7_8: Migration = object : Migration(7, 8) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `workout_session` ADD COLUMN `manualFinishAt` INTEGER")
        db.execSQL("CREATE TABLE IF NOT EXISTS `session_delete` (`id` TEXT NOT NULL, `uid` TEXT NOT NULL, PRIMARY KEY(`id`))")
    }
}

val MIGRATION_8_9: Migration = object : Migration(8, 9) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `profile` ADD COLUMN `sessionMinutes` INTEGER NOT NULL DEFAULT 60")
        db.execSQL("ALTER TABLE `onboarding_draft` ADD COLUMN `sessionMinutes` INTEGER NOT NULL DEFAULT 60")
    }
}

val MIGRATION_9_10: Migration = object : Migration(9, 10) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `profile` ADD COLUMN `homeDumbbellsMaxKg` INTEGER")
        db.execSQL("ALTER TABLE `profile` ADD COLUMN `homeHasMats` INTEGER")
        db.execSQL("ALTER TABLE `profile` ADD COLUMN `homeHasBench` INTEGER")
        db.execSQL("ALTER TABLE `profile` ADD COLUMN `homeHasBands` INTEGER")
        db.execSQL("ALTER TABLE `profile` ADD COLUMN `defaultPlace` TEXT NOT NULL DEFAULT 'GYM'")
        db.execSQL("ALTER TABLE `workout_session` ADD COLUMN `place` TEXT NOT NULL DEFAULT 'GYM'")
    }
}

val MIGRATION_10_11: Migration = object : Migration(10, 11) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `plan` ADD COLUMN `stage` INTEGER NOT NULL DEFAULT 1")
    }
}

val MIGRATION_11_12: Migration = object : Migration(11, 12) {
    override fun migrate(db: SupportSQLiteDatabase) {
        listOf("thighCm", "hipsCm", "chestCm", "armCm", "calfCm").forEach {
            db.execSQL("ALTER TABLE `body_metric` ADD COLUMN `$it` INTEGER")
        }
    }
}

val MIGRATION_12_13: Migration = object : Migration(12, 13) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS `training_group` (`uid` TEXT NOT NULL, `groupId` TEXT NOT NULL, `name` TEXT NOT NULL, `members` TEXT NOT NULL, `challengeType` TEXT NOT NULL, `challengeTarget` INTEGER NOT NULL, `inviteCode` TEXT, `inviteExpiresAt` INTEGER, `joinedWeek` TEXT NOT NULL, `announcedUntil` INTEGER NOT NULL, PRIMARY KEY(`uid`))")
        db.execSQL("CREATE TABLE IF NOT EXISTS `group_card` (`groupId` TEXT NOT NULL, `uid` TEXT NOT NULL, `name` TEXT NOT NULL, `streakWeeks` INTEGER NOT NULL, `workoutsThisMonth` INTEGER NOT NULL, `month` TEXT NOT NULL, `prCount` INTEGER NOT NULL, `weekStart` TEXT NOT NULL, `weekDone` INTEGER NOT NULL, `weekPlanned` INTEGER NOT NULL, `activeWeeks` TEXT NOT NULL, `joinedWeek` TEXT NOT NULL, PRIMARY KEY(`groupId`, `uid`))")
        db.execSQL("CREATE TABLE IF NOT EXISTS `group_activity` (`groupId` TEXT NOT NULL, `id` TEXT NOT NULL, `type` TEXT NOT NULL, `uid` TEXT NOT NULL, `params` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, PRIMARY KEY(`groupId`, `id`))")
    }
}
