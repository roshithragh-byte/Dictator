package com.fieldflow.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        FolderSlotEntity::class,
        RecordingEntity::class,
        TranscriptSegmentEntity::class,
        StructuredDocEntity::class,
        TrackMarkEntity::class,
        CaptureActionEntity::class,
        RecordingFtsEntity::class
    ],
    version = 4,
    exportSchema = true
)
abstract class FieldFlowDatabase : RoomDatabase() {
    abstract fun dao(): FieldFlowDao
    abstract fun captureActionDao(): CaptureActionDao

    companion object {
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `track_marks` (
                        `id` TEXT NOT NULL,
                        `recordingId` TEXT NOT NULL,
                        `positionMs` INTEGER NOT NULL,
                        `label` TEXT,
                        `createdAtEpochMs` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `capture_actions` (
                        `id` TEXT NOT NULL,
                        `recordingId` TEXT NOT NULL,
                        `routeType` TEXT NOT NULL,
                        `cleanedTranscript` TEXT NOT NULL,
                        `summaryText` TEXT NOT NULL,
                        `reminderCount` INTEGER NOT NULL,
                        `reminderTitles` TEXT NOT NULL,
                        `calendarEventIdsCsv` TEXT NOT NULL,
                        `reminderWorkIdsCsv` TEXT NOT NULL,
                        `savedFileUri` TEXT NOT NULL,
                        `savedFileName` TEXT NOT NULL,
                        `localFilePath` TEXT NOT NULL,
                        `markdownBody` TEXT NOT NULL,
                        `createdAtEpochMs` INTEGER NOT NULL,
                        `isUndone` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `capture_actions` ADD COLUMN `savedAudioUri` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `capture_actions` ADD COLUMN `localAudioPath` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `capture_actions` ADD COLUMN `audioOwnedByAction` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `capture_actions` ADD COLUMN `undoState` TEXT NOT NULL DEFAULT 'ACTIVE'")
                db.execSQL("UPDATE `capture_actions` SET `undoState` = 'UNDONE' WHERE `isUndone` = 1")
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_capture_actions_isUndone_createdAtEpochMs` ON `capture_actions` (`isUndone`, `createdAtEpochMs`)"
                )
            }
        }

        @Volatile
        private var instance: FieldFlowDatabase? = null

        fun getInstance(context: Context): FieldFlowDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    FieldFlowDatabase::class.java,
                    "fieldflow.db"
                ).addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
                    .build()
                    .also { instance = it }
            }
    }
}
