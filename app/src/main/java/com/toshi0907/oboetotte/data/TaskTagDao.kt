package com.toshi0907.oboetotte.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface TaskTagDao {
    @Insert
    suspend fun insert(tag: TaskTag): Long

    @Query("SELECT * FROM task_tags ORDER BY id ASC")
    fun getAll(): Flow<List<TaskTag>>

    @Update
    suspend fun update(tag: TaskTag)

    @Delete
    suspend fun delete(tag: TaskTag)

    @Insert
    suspend fun insertAll(tags: List<TaskTag>)

    @Query("DELETE FROM task_tags")
    suspend fun deleteAll()
}
