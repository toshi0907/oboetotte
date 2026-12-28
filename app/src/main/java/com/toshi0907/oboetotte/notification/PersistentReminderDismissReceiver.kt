package com.toshi0907.oboetotte.notification

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * 常駐通知がユーザーのスワイプで消されたとき(通知の`deleteIntent`)に、タスクが未完了のままであれば
 * 無音で再表示する。アプリ側の`cancel`では`deleteIntent`は送られないため、完了・スヌーズ等とは競合しない。
 */
class PersistentReminderDismissReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val taskId = intent.getLongExtra(ReminderScheduler.EXTRA_TASK_ID, -1L)
        if (taskId == -1L) return
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                PersistentReminder.restore(context, taskId)
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        fun pendingIntent(context: Context, taskId: Long): PendingIntent = PendingIntent.getBroadcast(
            context,
            taskId.toInt(),
            Intent(context, PersistentReminderDismissReceiver::class.java)
                .putExtra(ReminderScheduler.EXTRA_TASK_ID, taskId),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}
