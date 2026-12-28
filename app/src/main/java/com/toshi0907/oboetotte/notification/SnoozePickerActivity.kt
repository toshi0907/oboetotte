package com.toshi0907.oboetotte.notification

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.Modifier
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.setValue
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.lifecycleScope
import com.toshi0907.oboetotte.DueTimePresetSettings
import com.toshi0907.oboetotte.DueTimeSlot
import com.toshi0907.oboetotte.PostponeOption
import com.toshi0907.oboetotte.TaskDueShifter
import com.toshi0907.oboetotte.canReschedule
import com.toshi0907.oboetotte.data.AppDatabase
import com.toshi0907.oboetotte.data.Task
import com.toshi0907.oboetotte.data.attachmentGroupId
import com.toshi0907.oboetotte.oplog.OperationLogSource
import com.toshi0907.oboetotte.oplog.OperationLogger
import com.toshi0907.oboetotte.oplog.logLabel
import com.toshi0907.oboetotte.ui.theme.OboetotteTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 通知の「スヌーズ」ボタンから起動する、分数選択専用の透明な画面([Theme.Oboetotte.SnoozeDialog]で
 * ダイアログ以外の領域を透過)。Androidの通知は表示できるアクションボタンが最大3個程度に制限される
 * ため、[ReminderScheduler.SNOOZE_OPTIONS]の件数分ボタンを通知に直接並べる代わりにここで選ばせる。
 * スヌーズ(通知時刻のみずらす)の下に、期限そのものを「今夜」「明日の朝」へ移す延期([PostponeOption])も並べる
 * (未完了・期限あり・不定期以外のタスクのみ。docs/architecture/task-reschedule.md)。
 */
class SnoozePickerActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val taskId = intent.getLongExtra(ReminderScheduler.EXTRA_TASK_ID, -1L)
        if (taskId == -1L) {
            finish()
            return
        }

        // 延期の選択肢の表示判定・期限の突き合わせ用に、ダイアログを開いた時点のタスクを読み込む。
        var task by mutableStateOf<Task?>(null)
        lifecycleScope.launch {
            task = withContext(Dispatchers.IO) {
                AppDatabase.getInstance(applicationContext).taskDao().getById(taskId)
            }
        }
        val minutesOfDay = DueTimePresetSettings.getAll(applicationContext)

        setContent {
            // 「今夜」の有効判定の基準時刻。開いたまま夜の時刻を過ぎた場合にも無効化されるよう1分おきに更新する。
            val nowMillis by produceState(initialValue = System.currentTimeMillis()) {
                while (true) {
                    delay(60_000L)
                    value = System.currentTimeMillis()
                }
            }
            OboetotteTheme {
                AlertDialog(
                    onDismissRequest = { finish() },
                    title = { Text("スヌーズ") },
                    text = {
                        // 選択肢が増えたため、画面が低い・文字サイズが大きい場合でも全項目に届くようスクロール可能にする。
                        Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                            ReminderScheduler.SNOOZE_OPTIONS.forEach { option ->
                                TextButton(onClick = { snoozeAndFinish(taskId, option.minutes, option.label) }) {
                                    Text(option.label)
                                }
                            }
                            val loaded = task
                            if (loaded != null && !loaded.isDone && loaded.canReschedule()) {
                                HorizontalDivider()
                                Text(
                                    text = "期限を延期",
                                    style = MaterialTheme.typography.titleSmall
                                )
                                PostponeOption.entries.forEach { option ->
                                    TextButton(
                                        onClick = { postponeAndFinish(loaded, option, minutesOfDay) },
                                        // 「今夜」は設定の夜の時刻を過ぎていれば、また延期先が現在の期限以前
                                        // (前倒し)になる場合は選べない。
                                        enabled = option.targetAt(nowMillis, minutesOfDay, loaded.dueAt) != null
                                    ) {
                                        Text(option.label)
                                    }
                                }
                            }
                        }
                    },
                    confirmButton = {},
                    dismissButton = {
                        TextButton(onClick = { finish() }) {
                            Text("キャンセル")
                        }
                    }
                )
            }
        }
    }

    /**
     * タスクの期限([snapshot]の期限から変わっていない場合のみ)を[option]の時刻へ移して終了する。成功時は
     * [TaskDueShifter]が期限日時通知を消去し、新しい期限で通知を再登録する。完了済み・期限が既に変更済み等で
     * 延期できなかった場合は通知に触れず(スヌーズのキャンセル時と同様、元の通知が残る)、Toastで知らせる。
     */
    private fun postponeAndFinish(snapshot: Task, option: PostponeOption, minutesOfDay: Map<DueTimeSlot, Int>) {
        lifecycleScope.launch {
            val shifted = TaskDueShifter.shift(
                applicationContext,
                snapshot,
                OperationLogSource.NOTIFICATION,
                "延期(${option.label})"
            ) { current -> option.targetAt(System.currentTimeMillis(), minutesOfDay, current.dueAt) }
            if (!shifted) {
                // 押した時点で夜の時刻を過ぎていた・期限が変更済み等。通知は残したまま知らせる。
                Toast.makeText(applicationContext, "期限を延期できませんでした", Toast.LENGTH_SHORT).show()
            }
            finish()
        }
    }

    private fun snoozeAndFinish(taskId: Long, minutes: Long, label: String) {
        lifecycleScope.launch {
            val task = withContext(Dispatchers.IO) {
                AppDatabase.getInstance(applicationContext).taskDao().getById(taskId)
            }
            // 選択が確定した時点でのみ現在の通知を消す。ダイアログを何も選ばず閉じた場合は
            // 通知に触れず、元のリマインダー通知がそのまま残る(誤タップ対策)。
            // 常駐通知は完了するまで表示し続けるため消さず、指定時刻に音を鳴らして通知し直すだけにする。
            val keepNotification = task != null && PersistentReminder.shouldShow(task)
            if (!keepNotification) {
                NotificationManagerCompat.from(this@SnoozePickerActivity)
                    .cancel(ReminderScheduler.NOTIFICATION_TAG_DUE, taskId.toInt())
            }
            if (task != null && !task.isDone) {
                val scheduled = ReminderScheduler.scheduleSnooze(applicationContext, taskId, minutes)
                if (keepNotification && scheduled) {
                    // 通知が残ったままで受け付けられたか分かりにくいため、Toastで知らせる。
                    Toast.makeText(applicationContext, "${label}にもう一度通知します", Toast.LENGTH_SHORT).show()
                }
                OperationLogger.logAsync(
                    applicationContext,
                    OperationLogSource.NOTIFICATION,
                    "スヌーズ",
                    "${task.logLabel()} $label",
                    task.attachmentGroupId()
                )
            }
            finish()
        }
    }
}
