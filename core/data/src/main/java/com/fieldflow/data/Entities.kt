package com.fieldflow.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Fts4
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "folder_slots")
data class FolderSlotEntity(
    @PrimaryKey val id: String,
    val slotCode: String, // "A".."D"
    val name: String,
    val defaultTemplate: String
)

@Entity(tableName = "recordings")
data class RecordingEntity(
    @PrimaryKey val id: String,
    val folderId: String,
    val title: String,
    val audioPath: String,
    val txtPath: String,
    val durationMs: Long,
    val createdAtEpochMs: Long,
    val status: String // RECORDING, QUEUED, TRANSCRIBED, ERROR
)

@Entity(tableName = "transcript_segments")
data class TranscriptSegmentEntity(
    @PrimaryKey val id: String,
    val recordingId: String,
    val segmentIndex: Int,
    val startMs: Long,
    val endMs: Long,
    val rawText: String
)

@Entity(tableName = "structured_docs")
data class StructuredDocEntity(
    @PrimaryKey val id: String,
    val recordingId: String,
    val templateType: String,
    val markdownContent: String,
    val mdPath: String,
    val updatedAtEpochMs: Long
)

@Entity(tableName = "track_marks")
data class TrackMarkEntity(
    @PrimaryKey val id: String,
    val recordingId: String,
    val positionMs: Long,
    val label: String? = null,
    val createdAtEpochMs: Long = System.currentTimeMillis()
)

object UndoState {
    const val ACTIVE = "ACTIVE"
    const val UNDOING = "UNDOING"
    const val UNDONE = "UNDONE"
}

@Entity(
    tableName = "capture_actions",
    indices = [Index(value = ["isUndone", "createdAtEpochMs"])]
)
data class CaptureActionEntity(
    @PrimaryKey val id: String,
    val recordingId: String,
    val routeType: String,
    val cleanedTranscript: String,
    val summaryText: String,
    val reminderCount: Int,
    val reminderTitles: String,
    val calendarEventIdsCsv: String,
    val reminderWorkIdsCsv: String,
    val savedFileUri: String,
    val savedFileName: String,
    val localFilePath: String,
    val markdownBody: String,
    val createdAtEpochMs: Long,
    val isUndone: Boolean = false,
    @ColumnInfo(defaultValue = "")
    val savedAudioUri: String = "",
    @ColumnInfo(defaultValue = "")
    val localAudioPath: String = "",
    @ColumnInfo(defaultValue = "0")
    val audioOwnedByAction: Boolean = false,
    @ColumnInfo(defaultValue = "ACTIVE")
    val undoState: String = UndoState.ACTIVE
)

@Fts4
@Entity(tableName = "recording_fts")
data class RecordingFtsEntity(
    val recordingId: String,
    val title: String,
    val rawText: String,
    val structuredText: String
)
