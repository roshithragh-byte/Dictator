package com.fieldflow.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface FieldFlowDao {

    @Query("SELECT * FROM recordings ORDER BY createdAtEpochMs DESC")
    fun observeAllRecordings(): Flow<List<RecordingEntity>>

    @Query("SELECT * FROM recordings WHERE folderId = :folderId ORDER BY createdAtEpochMs DESC")
    fun observeRecordingsByFolder(folderId: String): Flow<List<RecordingEntity>>

    @Query("SELECT * FROM recordings ORDER BY createdAtEpochMs DESC LIMIT 1")
    suspend fun getLatestRecording(): RecordingEntity?

    @Query("SELECT * FROM recordings WHERE id = :recordingId LIMIT 1")
    suspend fun getRecordingById(recordingId: String): RecordingEntity?

    @Query("SELECT * FROM transcript_segments WHERE recordingId = :recordingId ORDER BY segmentIndex ASC")
    suspend fun getSegmentsForRecording(recordingId: String): List<TranscriptSegmentEntity>

    @Query("SELECT * FROM structured_docs WHERE recordingId = :recordingId ORDER BY updatedAtEpochMs DESC")
    suspend fun getStructuredDocsForRecording(recordingId: String): List<StructuredDocEntity>

    @Query(
        """
        SELECT r.* FROM recordings r
        INNER JOIN recording_fts f ON r.id = f.recordingId
        WHERE recording_fts MATCH :ftsQuery
        ORDER BY r.createdAtEpochMs DESC
        LIMIT 50
        """
    )
    suspend fun searchRecordingsFts(ftsQuery: String): List<RecordingEntity>

    @Query("SELECT * FROM recordings WHERE status IN (:statuses) ORDER BY createdAtEpochMs DESC")
    suspend fun getRecordingsByStatuses(statuses: List<String>): List<RecordingEntity>

    @Query("UPDATE recordings SET status = :status WHERE id = :recordingId")
    suspend fun updateRecordingStatus(recordingId: String, status: String)

    @Query("UPDATE recordings SET durationMs = :durationMs, status = :status WHERE id = :recordingId")
    suspend fun updateRecordingFinalized(recordingId: String, durationMs: Long, status: String)

    @Query("DELETE FROM recordings WHERE id = :recordingId")
    suspend fun deleteRecordingById(recordingId: String)

    @Query("SELECT * FROM track_marks WHERE recordingId = :recordingId ORDER BY positionMs ASC")
    suspend fun getTrackMarksForRecording(recordingId: String): List<TrackMarkEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTrackMark(trackMark: TrackMarkEntity)

    @Query("DELETE FROM track_marks WHERE id = :trackMarkId")
    suspend fun deleteTrackMarkById(trackMarkId: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertRecording(recording: RecordingEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSegments(segments: List<TranscriptSegmentEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertStructuredDoc(doc: StructuredDocEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertFts(fts: RecordingFtsEntity)
}
