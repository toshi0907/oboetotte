package com.toshi0907.oboetotte.notification

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.toshi0907.oboetotte.TaskCompletion
import com.toshi0907.oboetotte.data.AppDatabase
import com.toshi0907.oboetotte.data.NotificationLog
import com.toshi0907.oboetotte.oplog.OperationLogSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class ReminderReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.getBooleanExtra(ReminderScheduler.EXTRA_IS_TEST, false)) {
            ReminderNotifier.showNotification(context, ReminderNotifier.TEST_NOTIFICATION_ID, "テスト通知です。これが届けば設定は正しく動作しています。", showTaskActions = false, url = null, dueAt = null, vibrationPattern = null)
            return
        }

        val taskId = intent.getLongExtra(ReminderScheduler.EXTRA_TASK_ID, -1L)
        if (taskId == -1L) return
        val isSnooze = intent.getBooleanExtra(ReminderScheduler.EXTRA_IS_SNOOZE, false)
        val isAutoSnooze = intent.getBooleanExtra(ReminderScheduler.EXTRA_IS_AUTO_SNOOZE, false)

        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val db = AppDatabase.getInstance(context)
                val task = db.taskDao().getById(taskId)
                if (task != null && !task.isDone) {
                    val posted = ReminderNotifier.showTaskNotification(context, task)
                    if (posted) {
                        // 表示中に別経路で完了・編集されていた場合に、常駐通知が残り続けないようにする。
                        PersistentReminder.cancelIfStale(context, task)
                        val notifyOnlySuffix = if (task.notifyOnlyMode) "(通知のみ・自動完了)" else ""
                        val condition = when {
                            isAutoSnooze -> "オートスヌーズ経由の再通知"
                            isSnooze -> "スヌーズ経由の再通知"
                            else -> "期限到達"
                        } + notifyOnlySuffix
                        db.notificationLogDao().insertAndTrim(
                            NotificationLog(
                                triggeredAt = System.currentTimeMillis(),
                                taskTitle = task.title,
                                triggerCondition = condition
                            )
                        )
                        if (task.notifyOnlyMode) {
                            // 通知が実際に表示できた時点でのみ完了扱いにする(権限が無く表示できなかった
                            // 場合は完了させず、通知されないままタスクが消えてしまうことを避ける)。
                            // 繰り返しタスクの次回分生成・アラーム再スケジュールもTaskCompletion.completeに含まれる。
                            TaskCompletion.complete(context, task, OperationLogSource.AUTO)
                        } else {
                            // オートスヌーズが設定されたタスクは、未完了のまま指定間隔が経過するたびに
                            // 再通知を繰り返す(上限なし)。手動スヌーズ・アプリ側の編集等でこのアラームの
                            // 枠(taskIdをrequestCodeとするPendingIntent)が上書きされれば、その時点を
                            // 基準に次回分が計算し直される。タスク完了時はReminderScheduler.cancelで
                            // このアラームごと止まる。
                            val autoSnoozeMinutes = task.autoSnoozeMinutes
                            if (autoSnoozeMinutes != null && autoSnoozeMinutes > 0) {
                                ReminderScheduler.scheduleAutoSnooze(context, taskId, autoSnoozeMinutes)
                            }
                        }
                    }
                }
            } finally {
                pendingResult.finish()
            }
        }
    }
}
