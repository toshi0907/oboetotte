package com.toshi0907.oboetotte.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface TaskAttachmentDao {
    @Insert
    suspend fun insert(attachment: TaskAttachment): Long

    @Insert
    suspend fun insertAll(attachments: List<TaskAttachment>)

    @Query("SELECT * FROM task_attachments ORDER BY createdAt ASC")
    fun getAll(): Flow<List<TaskAttachment>>

    @Query("SELECT * FROM task_attachments WHERE taskId = :taskId ORDER BY createdAt ASC")
    suspend fun getForTask(taskId: Long): List<TaskAttachment>

    /** 最新の添付ファイル。新旧は保持件数による自動削除(AttachmentRetention)と同じくid(追加順)で判定する。 */
    @Query("SELECT * FROM task_attachments WHERE taskId = :taskId ORDER BY id DESC LIMIT 1")
    suspend fun getLatestForTask(taskId: Long): TaskAttachment?

    @Delete
    suspend fun delete(attachment: TaskAttachment)

    @Query("DELETE FROM task_attachments WHERE taskId = :taskId")
    suspend fun deleteForTask(taskId: Long)

    @Query("DELETE FROM task_attachments")
    suspend fun deleteAll()
}
