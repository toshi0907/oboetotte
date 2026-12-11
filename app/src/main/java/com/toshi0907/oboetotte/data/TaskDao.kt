package com.toshi0907.oboetotte.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface TaskDao {
    @Insert
    suspend fun insert(task: Task): Long

    @Query("SELECT * FROM tasks ORDER BY isDone ASC, dueAt IS NULL ASC, dueAt ASC, id DESC")
    fun getAll(): Flow<List<Task>>

    @Query("SELECT * FROM tasks WHERE id = :taskId LIMIT 1")
    suspend fun getById(taskId: Long): Task?

    @Query("SELECT * FROM tasks WHERE dueAt IS NOT NULL AND isDone = 0")
    suspend fun getPendingWithDueDate(): List<Task>

    @Query(
        "SELECT * FROM tasks WHERE latitude IS NOT NULL AND longitude IS NOT NULL " +
            "AND radiusMeters IS NOT NULL AND isDone = 0"
    )
    suspend fun getPendingWithLocation(): List<Task>

    /**
     * WHERE句にisDone != :isDoneを含めることで、対象の行が実際にこの呼び出しで
     * 状態遷移した場合にのみ1を返す(既に同じ状態であれば0件更新・0を返す)。
     * [com.toshi0907.oboetotte.TaskCompletion.complete]が、同じタスクへ同時に
     * 呼ばれた複数の完了処理(例: 通知のみタスクの自動完了とアプリ内の手動完了が
     * ほぼ同時に発生した場合)のうち片方だけを実処理させ、繰り返しタスクの次回分が
     * 重複生成されないようにするために使う。完了日時([Task.completedAt])もあわせて更新する
     * (完了にする場合は[completedAt]に現在時刻、未完了に戻す場合はnullを渡す)。
     */
    @Query(
        "UPDATE tasks SET isDone = :isDone, completedAt = :completedAt " +
            "WHERE id = :taskId AND isDone != :isDone"
    )
    suspend fun setDone(taskId: Long, isDone: Boolean, completedAt: Long?): Int

    /**
     * 完了日時が[cutoff]より前の完了済みタスク(トップレベル・サブタスクの両方)。完了済みタスクの
     * 自動削除([com.toshi0907.oboetotte.CompletedTaskCleanup])で削除対象を求めるために使う。
     */
    @Query("SELECT * FROM tasks WHERE isDone = 1 AND completedAt IS NOT NULL AND completedAt < :cutoff")
    suspend fun getCompletedBefore(cutoff: Long): List<Task>

    @Update
    suspend fun update(task: Task)

    @Query("UPDATE tasks SET checklist = :checklist WHERE id = :taskId")
    suspend fun setChecklist(taskId: Long, checklist: String?)

    /**
     * 期限切れタスクのリスケ用。未完了かつ期限・繰り返しルール・不定期の日付が読み込み時([expectedDueAt]/
     * [expectedRepeatRule]/[expectedRepeatDates]。NULLも`IS`で比較)のままの場合のみ、期限と不定期の日付だけを
     * 書き換える(完了処理・編集等と並行しても他の列や新しい値を古い値で上書きしない)。更新した行数を返す。
     */
    @Query(
        "UPDATE tasks SET dueAt = :newDueAt, repeatDates = :newRepeatDates " +
            "WHERE id = :taskId AND isDone = 0 AND dueAt = :expectedDueAt " +
            "AND repeatRule IS :expectedRepeatRule AND repeatDates IS :expectedRepeatDates"
    )
    suspend fun reschedule(
        taskId: Long,
        expectedDueAt: Long,
        expectedRepeatRule: String?,
        expectedRepeatDates: String?,
        newDueAt: Long,
        newRepeatDates: String?
    ): Int

    @Query("UPDATE tasks SET listId = NULL WHERE listId = :listId")
    suspend fun clearListId(listId: Long)

    @Query("UPDATE tasks SET vibrationPatternId = NULL WHERE vibrationPatternId = :patternId")
    suspend fun clearVibrationPatternId(patternId: Long)

    /**
     * [groupId]をattachmentGroupId()(=seriesId ?: id)として持つタスクの件数。
     * タスク削除時、同じ繰り返しシリーズの他のインスタンスがまだ残っているかどうかを判定し、
     * 共有中の添付ファイルを誤って削除しないために使う。
     */
    @Query("SELECT COUNT(*) FROM tasks WHERE seriesId = :groupId OR (seriesId IS NULL AND id = :groupId)")
    suspend fun countByAttachmentGroup(groupId: Long): Int

    /** 削除した行数を返す(既に削除済みの場合は0)。 */
    @Delete
    suspend fun delete(task: Task): Int

    @Insert
    suspend fun insertAll(tasks: List<Task>)

    @Query("DELETE FROM tasks")
    suspend fun deleteAll()
}
