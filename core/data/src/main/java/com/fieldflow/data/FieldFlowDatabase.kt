package com.fieldflow.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        FolderSlotEntity::class,
        RecordingEntity::class,
        TranscriptSegmentEntity::class,
        StructuredDocEntity::class,
        TrackMarkEntity::class,
        RecordingFtsEntity::class
    ],
    version = 2,
    exportSchema = true
)
abstract class FieldFlowDatabase : RoomDatabase() {
    abstract fun dao(): FieldFlowDao

    companion object {
        @Volatile
        private var instance: FieldFlowDatabase? = null

        fun getInstance(context: Context): FieldFlowDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    FieldFlowDatabase::class.java,
                    "fieldflow.db"
                ).fallbackToDestructiveMigration().build().also { instance = it }
            }
    }
}
