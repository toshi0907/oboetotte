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

    /**
     * 期限なし・未完了のトップレベルタスクの件数。期限なしタスクの見直し通知
     * ([com.toshi0907.oboetotte.notification.NoDueReviewReceiver])が使う。一覧の「期限なし」フィルタと
     * 同じくトップレベルのタスクのみを数える(サブタスクは親ごと表示されるため数えない)。
     */
    @Query("SELECT COUNT(*) FROM tasks WHERE dueAt IS NULL AND isDone = 0 AND parentTaskId IS NULL")
    suspend fun countPendingTopLevelWithoutDueDate(): Int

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
     * 期限切れタスクのリスケ用。未完了かつ期限・繰り返しルールが読み込み時([expectedDueAt]/[expectedRepeatRule]。
     * NULLも`IS`で比較)のままで、不定期(`CUSTOM_DATES`)でない場合のみ期限だけを書き換える(完了処理・編集等と
     * 並行しても他の列や新しい値を古い値で上書きしない)。期限を後ろへずらした場合は先送り回数([Task.postponeCount])も
     * 1増やす。更新した行数を返す。
     */
    @Query(
        "UPDATE tasks SET dueAt = :newDueAt, " +
            "postponeCount = postponeCount + " +
            "CASE WHEN :newDueAt > :expectedDueAt AND postponeCount < 2147483647 THEN 1 ELSE 0 END " +
            "WHERE id = :taskId AND isDone = 0 AND dueAt = :expectedDueAt " +
            "AND repeatRule IS :expectedRepeatRule AND repeatRule IS NOT 'CUSTOM_DATES'"
    )
    suspend fun reschedule(taskId: Long, expectedDueAt: Long, expectedRepeatRule: String?, newDueAt: Long): Int

    @Query("UPDATE tasks SET tagIds = :tagIds WHERE id = :taskId")
    suspend fun setTagIds(taskId: Long, tagIds: String?)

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

    /**
     * 添付ファイルの保持件数([Task.attachmentKeepCount])を、[groupId]をattachmentGroupId()として持つ
     * 繰り返しシリーズの全インスタンスへまとめて設定する。
     */
    @Query("UPDATE tasks SET attachmentKeepCount = :keepCount WHERE seriesId = :groupId OR (seriesId IS NULL AND id = :groupId)")
    suspend fun updateAttachmentKeepCountForGroup(groupId: Long, keepCount: Int?)

    /**
     * [groupId]の繰り返しシリーズの添付ファイルの保持件数。最も新しいインスタンス(idが最大)の値を使う。
     * シリーズのタスクが残っていない場合や、すべて保持する設定の場合はnull。
     */
    @Query("SELECT attachmentKeepCount FROM tasks WHERE seriesId = :groupId OR (seriesId IS NULL AND id = :groupId) ORDER BY id DESC LIMIT 1")
    suspend fun getAttachmentKeepCountForGroup(groupId: Long): Int?

    /** 削除した行数を返す(既に削除済みの場合は0)。 */
    @Delete
    suspend fun delete(task: Task): Int

    @Insert
    suspend fun insertAll(tasks: List<Task>)

    @Query("DELETE FROM tasks")
    suspend fun deleteAll()
}
