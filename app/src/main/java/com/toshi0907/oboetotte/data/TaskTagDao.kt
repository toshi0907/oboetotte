package com.toshi0907.oboetotte.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface TaskTagDao {
    @Insert
    suspend fun insert(tag: TaskTag): Long

    @Query("SELECT * FROM task_tags ORDER BY id ASC")
    fun getAll(): Flow<List<TaskTag>>

    @Query("UPDATE task_tags SET name = :name WHERE id = :id")
    suspend fun setName(id: Long, name: String)

    @Delete
    suspend fun delete(tag: TaskTag)

    @Insert
    suspend fun insertAll(tags: List<TaskTag>)

    @Query("DELETE FROM task_tags")
    suspend fun deleteAll()
}
