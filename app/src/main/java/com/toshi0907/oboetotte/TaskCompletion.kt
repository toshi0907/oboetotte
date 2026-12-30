package com.toshi0907.oboetotte

import android.content.Context
import androidx.core.app.NotificationManagerCompat
import androidx.room.withTransaction
import com.toshi0907.oboetotte.data.AppDatabase
import com.toshi0907.oboetotte.data.Task
import com.toshi0907.oboetotte.data.attachmentGroupId
import com.toshi0907.oboetotte.holiday.HolidayCalendar
import com.toshi0907.oboetotte.notification.LocationReminderManager
import com.toshi0907.oboetotte.notification.PersistentReminder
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
    /**
     * @param keepDueNotification trueなら表示中の期限日時通知を消さずに残す。表示と同時に完了する
     * 「通知のみタスク」の自動完了用(消すと通知を見ることも「リンクを開く」等を押すこともできないため)。
     */
    suspend fun complete(
        context: Context,
        task: Task,
        source: String,
        keepDueNotification: Boolean = false
    ) {
        // アプリ内のチェックボックスなど、通知の「完了」ボタン
        // (notification/CompleteReceiver、既にここへ来る前に自身の通知を消去済み)以外の経路で
        // 完了させた場合、そのタスクの期限日時・位置情報の通知が表示されたまま残ってしまう
        // (アラームのキャンセルとは別に、表示済みの通知自体は明示的にcancelしないと消えない)。
        // 完了処理の入口をここに集約しているため、ここで両タグとも消去しておけば経路によらず
        // 常に同期する(keepDueNotificationの場合の期限日時通知を除く)。
        NotificationManagerCompat.from(context).apply {
            if (!keepDueNotification) cancel(ReminderScheduler.NOTIFICATION_TAG_DUE, task.id.toInt())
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
        if (updatedRows == 0) {
            // 通知の表示と並行して完了・削除されていた場合、残す指定でも古い通知になるため消す。
            if (keepDueNotification) {
                NotificationManagerCompat.from(context).cancel(ReminderScheduler.NOTIFICATION_TAG_DUE, task.id.toInt())
            }
            return
        }
        // 上の消去から完了状態への更新までの間に常駐通知が再表示された場合に備え、更新後にもう一度消す。
        if (!keepDueNotification) {
            NotificationManagerCompat.from(context).cancel(ReminderScheduler.NOTIFICATION_TAG_DUE, task.id.toInt())
        }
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
            // 添付の保持件数は、編集画面での変更(TaskViewModel.updateTaskがシリーズ全体へ1トランザクションで反映)と
            // 食い違わないよう、完了分の値の読み直しと次回分の挿入を1トランザクションで行う。SQLiteの書き込みは直列化
            // されるため、編集が先なら新しい値を引き継ぎ、後なら編集の一括更新が挿入済みの次回分にも及ぶ。古い値の
            // 次回分が一時的にでも見える状態(それを基に添付が削除されうる)は生じない。
            val inserted = AppDatabase.getInstance(context).withTransaction {
                val keepCount = taskDao.getById(task.id)?.attachmentKeepCount
                val toInsert = nextTask.copy(attachmentKeepCount = keepCount)
                toInsert.copy(id = taskDao.insert(toInsert))
            }
            ReminderScheduler.schedule(context, inserted)
            // 期限切れをまとめて消化している場合等、次回分の期限も既に過ぎていれば常駐通知を表示する。
            PersistentReminder.restore(context, inserted.id)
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
