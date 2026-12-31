package com.toshi0907.oboetotte.data

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert

@Dao
interface CalendarSyncEventDao {
    @Query("SELECT * FROM calendar_sync_events")
    suspend fun getAll(): List<CalendarSyncEvent>

    @Upsert
    suspend fun upsert(event: CalendarSyncEvent)

    @Query("DELETE FROM calendar_sync_events WHERE taskId = :taskId")
    suspend fun delete(taskId: Long)

    @Query("DELETE FROM calendar_sync_events WHERE installId != :installId")
    suspend fun deleteOtherInstalls(installId: String)
}
