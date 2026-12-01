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
    version = 3,
    exportSchema = true
)
abstract class FieldFlowDatabase : RoomDatabase() {
    abstract fun dao(): FieldFlowDao
    abstract fun captureActionDao(): CaptureActionDao

    companion object {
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

        @Volatile
        private var instance: FieldFlowDatabase? = null

        fun getInstance(context: Context): FieldFlowDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    FieldFlowDatabase::class.java,
                    "fieldflow.db"
                ).addMigrations(MIGRATION_2_3)
                    .fallbackToDestructiveMigration()
                    .build()
                    .also { instance = it }
            }
    }
}
