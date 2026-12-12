package com.toshi0907.oboetotte.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface ChecklistTemplateDao {
    @Insert
    suspend fun insert(template: ChecklistTemplate): Long

    @Query("SELECT * FROM checklist_templates ORDER BY name ASC, id ASC")
    fun getAll(): Flow<List<ChecklistTemplate>>

    @Query("SELECT * FROM checklist_templates WHERE name = :name ORDER BY id ASC LIMIT 1")
    suspend fun findByName(name: String): ChecklistTemplate?

    /** 更新した行数を返す(削除済みのテンプレートなら0)。 */
    @Update
    suspend fun update(template: ChecklistTemplate): Int

    @Delete
    suspend fun delete(template: ChecklistTemplate)

    @Insert
    suspend fun insertAll(templates: List<ChecklistTemplate>)

    @Query("DELETE FROM checklist_templates")
    suspend fun deleteAll()
}
