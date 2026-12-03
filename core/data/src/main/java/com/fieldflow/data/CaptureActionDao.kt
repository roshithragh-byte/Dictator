package com.fieldflow.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface CaptureActionDao {

    @Query("SELECT * FROM capture_actions WHERE isUndone = 0 AND undoState = 'ACTIVE' ORDER BY createdAtEpochMs DESC LIMIT :limit")
    fun observeRecentActions(limit: Int = 30): Flow<List<CaptureActionEntity>>

    @Query("SELECT * FROM capture_actions WHERE id = :id LIMIT 1")
    suspend fun getActionById(id: String): CaptureActionEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAction(action: CaptureActionEntity)

    @Query("UPDATE capture_actions SET undoState = 'UNDOING' WHERE id = :id AND isUndone = 0 AND undoState = 'ACTIVE'")
    suspend fun tryBeginUndo(id: String): Int

    @Query("SELECT * FROM capture_actions WHERE undoState = 'UNDOING'")
    suspend fun getUndoingActions(): List<CaptureActionEntity>

    @Query("UPDATE capture_actions SET isUndone = 1, undoState = 'UNDONE' WHERE id = :id")
    suspend fun markUndone(id: String)

    @Query("DELETE FROM capture_actions WHERE id = :id")
    suspend fun deleteActionById(id: String)
}
