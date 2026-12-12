package com.toshi0907.oboetotte

import android.content.Context
import androidx.core.app.NotificationManagerCompat
import com.toshi0907.oboetotte.data.AppDatabase
import com.toshi0907.oboetotte.data.Task
import com.toshi0907.oboetotte.data.attachmentGroupId
import com.toshi0907.oboetotte.holiday.HolidayCalendar
import com.toshi0907.oboetotte.notification.LocationReminderManager
import com.toshi0907.oboetotte.notification.ReminderScheduler
import com.toshi0907.oboetotte.oplog.OperationLogger
import com.toshi0907.oboetotte.oplog.logLabel
import com.toshi0907.oboetotte.widget.refreshTaskWidget
import java.time.Instant
import java.time.ZoneId

/**
 * タスクを完了にする処理の実体。アプリ内(TaskViewModel)と通知の「完了」アクション
 * (notification/CompleteReceiver)の両方から共通で呼び出し、繰り返しタスクの
 * 次回分生成ロジックを一箇所にまとめている。実際に完了状態へ遷移させた場合のみ、[source]
 * (操作の経路、[com.toshi0907.oboetotte.oplog.OperationLogSource])付きで操作ログを記録する。
 */
object TaskCompletion {
    suspend fun complete(context: Context, task: Task, source: String) {
        // アプリ内のチェックボックスや「通知のみタスク」の自動完了など、通知の「完了」ボタン
        // (notification/CompleteReceiver、既にここへ来る前に自身の通知を消去済み)以外の経路で
        // 完了させた場合、そのタスクの期限日時・位置情報の通知が表示されたまま残ってしまう
        // (アラームのキャンセルとは別に、表示済みの通知自体は明示的にcancelしないと消えない)。
        // 完了処理の入口をここに集約しているため、ここで両タグとも消去しておけば経路によらず
        // 常に同期する。
        NotificationManagerCompat.from(context).apply {
            cancel(ReminderScheduler.NOTIFICATION_TAG_DUE, task.id.toInt())
            cancel(ReminderScheduler.NOTIFICATION_TAG_LOCATION, task.id.toInt())
        }

        val taskDao = AppDatabase.getInstance(context).taskDao()
        // taskDao.setDoneはisDone != trueの行にしか一致しないため、同じタスクに対して
        // ほぼ同時に呼ばれた複数回のcomplete呼び出し(例: 通知のみタスクの自動完了と
        // アプリ内の手動完了が競合した場合)のうち、実際に状態を遷移させた1回だけが
        // 0件超の更新件数を得る。他方はここで早期returnし、繰り返しタスクの次回分が
        // 重複生成されるのを防ぐ(呼び出し元から渡されたtaskスナップショットのisDoneは
        // 古い可能性があるため、DBへの書き込み結果そのものを正としてチェックする)。
        val completedAt = System.currentTimeMillis()
        val updatedRows = taskDao.setDone(task.id, true, completedAt)
        if (updatedRows == 0) return
        // チェックリストは詳細画面から別のコルーチンで更新されるため、渡されたスナップショットではなく
        // DBの最新値を次回分へ引き継ぐ(他の項目は従来どおりスナップショットを使う)。
        val latest = taskDao.getById(task.id) ?: task
        val latestChecklist = latest.checklist
        ReminderScheduler.cancel(context, task.id)
        LocationReminderManager.unregister(context, task.id)

        val rule = task.repeatRule
        val dueAt = task.dueAt
        val daysOfWeek = RepeatRule.parseDaysOfWeek(task.repeatDaysOfWeek)
        val intervalDays = task.repeatIntervalDays?.takeIf { it in RepeatRule.INTERVAL_DAYS_RANGE }
        val customDates = RepeatRule.parseDates(task.repeatDates)
        val computedNextDueAt = when {
            rule == null || dueAt == null -> null
            // 最後の日付だった場合はnullになり、次回分は作らずシリーズを終える。
            rule == RepeatRule.CUSTOM_DATES -> RepeatRule.nextDueAtCustomDates(dueAt, customDates)
            rule == RepeatRule.AFTER_COMPLETION ->
                intervalDays?.let { RepeatRule.nextDueAtAfterCompletion(dueAt, completedAt, it) }
            rule == RepeatRule.WEEKLY_DAYS && daysOfWeek.isEmpty() -> null
            else -> RepeatRule.nextDueAt(dueAt, rule, daysOfWeek)
        }?.let { candidate ->
            // 祝日スキップ・一時停止期間にあたる回は飛ばし、次の有効な回まで進める(不定期は対象外)。
            val skip = SkipSettings.of(
                task,
                if (task.skipHolidays) HolidayCalendar.getHolidays(context) else emptySet()
            )
            RepeatRule.skipToValid(candidate, rule ?: return@let candidate, daysOfWeek, skip)
        }
        var nextDueAt: Long? = null
        if (computedNextDueAt != null) {
            // seriesIdを引き継ぐことで、次回分のタスクも同じattachmentGroupId()を持ち、
            // 添付ファイルが繰り返しシリーズ全体で共有され続ける(完了時に消えない)。
            val nextTask = task.copy(
                id = 0,
                isDone = false,
                completedAt = null,
                dueAt = computedNextDueAt,
                // 先送り回数は回ごとに数えるため、次回分は0から。
                postponeCount = 0,
                // チェックリストの項目は引き継ぎ、チェックはすべて外す。
                checklist = Checklist.resetChecks(latestChecklist),
                // タグも同様に、詳細画面以外(タグ削除等)で更新されている可能性があるためDBの最新値を引き継ぐ。
                tagIds = latest.tagIds,
                // 添付ファイルの保持件数もシリーズ全体へ別途反映されるため、DBの最新値を引き継ぐ。
                attachmentKeepCount = latest.attachmentKeepCount,
                // 不定期の日付は、次回の期限より前(消化済み)の分を除いて引き継ぐ。
                repeatDates = if (rule == RepeatRule.CUSTOM_DATES) {
                    val nextDate = Instant.ofEpochMilli(computedNextDueAt).atZone(ZoneId.systemDefault()).toLocalDate()
                    RepeatRule.formatDates(customDates.filter { it >= nextDate })
                } else {
                    task.repeatDates
                },
                seriesId = task.attachmentGroupId()
            ).let { next ->
                // 一時停止期間は、次回の期限の時点で既に終わっていれば破棄する(終了後も残り続けないように)。
                val nextDate = Instant.ofEpochMilli(computedNextDueAt).atZone(ZoneId.systemDefault()).toLocalDate()
                val pauseEnd = RepeatRule.parseDate(next.pauseEndDate)
                if (pauseEnd == null || pauseEnd < nextDate) {
                    next.copy(pauseStartDate = null, pauseEndDate = null)
                } else {
                    next
                }
            }
            val newId = taskDao.insert(nextTask)
            // latestを読んでから次回分を挿入するまでの間に編集画面でシリーズの添付保持件数が変更されると、次回分だけ
            // 古い値になる(保持件数は最も新しいインスタンスの値を使うため変更が無効になる)。シリーズ全体へ反映済みの
            // 完了分の値を読み直し、食い違っていれば次回分を含むシリーズ全体を揃える。
            val keepCountNow = taskDao.getById(task.id)?.attachmentKeepCount
            if (keepCountNow != nextTask.attachmentKeepCount) {
                taskDao.updateAttachmentKeepCountForGroup(nextTask.attachmentGroupId(), keepCountNow)
            }
            val inserted = nextTask.copy(id = newId, attachmentKeepCount = keepCountNow)
            ReminderScheduler.schedule(context, inserted)
            LocationReminderManager.register(context, inserted)
            nextDueAt = inserted.dueAt
        }
        OperationLogger.log(
            context,
            source,
            "タスク完了",
            task.logLabel() + nextDueAt?.let { "(次回分: ${formatDueAt(it)})" }.orEmpty(),
            task.attachmentGroupId()
        )
        refreshTaskWidget(context)
    }
}
