package com.toshi0907.oboetotte.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "tasks")
data class Task(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val title: String,
    val isDone: Boolean = false,
    val dueAt: Long? = null,
    val listId: Long? = null,
    val parentTaskId: Long? = null,
    val repeatRule: String? = null,
    val repeatDaysOfWeek: String? = null,
    // repeatRuleがRepeatRule.AFTER_COMPLETIONの場合の間隔(日数、1以上)。完了日からこの日数後を
    // 次回の期限にする。それ以外のルールではnull(詳細はdocs/architecture/repeat-tasks.md)。
    val repeatIntervalDays: Int? = null,
    // repeatRuleがRepeatRule.CUSTOM_DATES(不定期)の場合の日付(ISO-8601の`yyyy-MM-dd`をカンマ区切り)。
    // それ以外のルールではnull(詳細はdocs/architecture/repeat-tasks.md)。
    val repeatDates: String? = null,
    // 繰り返しの次回の期限が日本の祝日(holiday/HolidayCalendar)にあたる場合、その回を飛ばす。
    // 不定期(CUSTOM_DATES)以外の繰り返しルールでのみ有効(詳細はdocs/architecture/repeat-tasks.md)。
    val skipHolidays: Boolean = false,
    // 繰り返しの一時停止期間(ISO-8601の`yyyy-MM-dd`、両端を含む)。この期間に入る回は飛ばす。
    // 両方設定されている場合のみ有効で、終了日を過ぎると次回分の生成時に破棄する。
    val pauseStartDate: String? = null,
    val pauseEndDate: String? = null,
    val locationName: String? = null,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val radiusMeters: Int? = null,
    val notifyOnArrival: Boolean = false,
    val notifyOnDeparture: Boolean = false,
    val url: String? = null,
    val memo: String? = null,
    // チェックリスト。1行1項目で行頭の`[x] `/`[ ] `がチェック状態を表す(Checklistで相互変換する)。
    // 項目が無ければnull。詳細はdocs/architecture/task-checklist.md。
    val checklist: String? = null,
    val seriesId: Long? = null,
    val autoSnoozeMinutes: Long? = null,
    // trueの場合、期限日時通知(ReminderReceiver)を実際に表示できた時点で自動的にタスクを完了扱いにする
    // (通知されること自体が重要で、完了操作の確認は不要なタスク向け)。この場合、通知には「完了」/「スヌーズ」
    // ボタンを出さず、オートスヌーズ(autoSnoozeMinutes)も併用しない(TaskViewModel.updateTaskがnullへ正規化する)。
    val notifyOnlyMode: Boolean = false,
    // trueの場合、期限日時通知を「常駐」にし、タスクが完了するまで表示し続ける(falseは通常の通知)。
    // 通知のみタスク(notifyOnlyMode)とは併用しない。詳細はdocs/architecture/persistent-notification.md。
    val persistentNotification: Boolean = false,
    // 通知時に使うバイブレーションパターン(VibrationPattern.id)。nullならパターンを使わず、
    // 通知チャンネル標準のバイブレーションのまま(詳細はdocs/architecture/vibration-patterns.md)。
    val vibrationPatternId: Long? = null,
    // 完了日時(epoch millis)。完了状態にした時点で記録し、未完了に戻すとnullに戻す。完了から一定期間
    // 経過したタスクの自動削除(CompletedTaskCleanup)の判定に使う。
    // 詳細はdocs/architecture/completed-task-cleanup.md。
    val completedAt: Long? = null,
    // タグ(TaskTag.id)をカンマ区切り・昇順で保持する(TaskTagsで相互変換)。タグが無ければnull。
    // 詳細はdocs/architecture/task-tags.md。
    val tagIds: String? = null,
    // 先送り回数(期限を後ろへずらした回数。Issue #159)。編集での後ろ倒し・リスケ・ワンタップ延期・通知からの延期で
    // 1増やす(通知のスヌーズ・前倒しは数えない)。繰り返しタスクは次回分の生成時に0へ戻す。
    // 詳細はdocs/architecture/postpone-count.md。
    val postponeCount: Int = 0,
    // 繰り返しシリーズの添付ファイルの保持件数(Issue #160)。nullならすべて保持、1〜99なら新しい添付を追加した
    // 時点で最新N件を超えた古い分を自動削除する。シリーズの全インスタンスで同じ値を持つ(編集時にシリーズ全体へ
    // 反映し、次回分の生成時にも引き継ぐ)。繰り返しなしのタスクではnull。詳細はdocs/architecture/task-attachments.md。
    val attachmentKeepCount: Int? = null
)

/**
 * 添付ファイルの紐付け先ID。繰り返しタスクが完了して次回分が生成されても添付ファイルが
 * 引き継がれ、かつ同じ繰り返しシリーズの全インスタンス(過去の完了済み分を含む)で
 * 追加・削除が連動するよう、[TaskAttachment.taskId]にはタスク自身の[Task.id]ではなく
 * この値を使う。[seriesId]が未設定(単発タスク、またはまだ一度も完了していない繰り返し
 * タスクの初回インスタンス)であれば自分自身の[Task.id]がそのままシリーズの識別子になる。
 */
fun Task.attachmentGroupId(): Long = seriesId ?: id
