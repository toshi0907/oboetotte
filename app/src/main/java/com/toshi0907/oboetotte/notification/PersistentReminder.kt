package com.toshi0907.oboetotte.notification

import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import androidx.core.app.NotificationManagerCompat
import com.toshi0907.oboetotte.data.AppDatabase
import com.toshi0907.oboetotte.data.Task

/**
 * 常駐通知([Task.persistentNotification])の表示状態の同期を担う。「常駐設定・未完了・期限到来済み」の
 * タスクの期限日時通知は常に表示されているべき、という条件だけで判定し、表示状態自体は保存しない。
 * 最初の表示とスヌーズ後の再通知(音あり)は[ReminderReceiver]が行い、ここでは無音での再表示・消去のみを行う。
 * 詳細はdocs/architecture/persistent-notification.md。
 */
object PersistentReminder {
    /** 通知のみタスクは表示と同時に完了するため、常駐の対象外とする。 */
    fun isEnabled(task: Task): Boolean = task.persistentNotification && !task.notifyOnlyMode

    /** [now]の時点で[task]の常駐通知が表示されているべきか。 */
    fun shouldShow(task: Task, now: Long = System.currentTimeMillis()): Boolean =
        isEnabled(task) && !task.isDone && task.dueAt != null && task.dueAt <= now

    /** 表示されているべきであれば、DBの最新の内容で無音で(再)表示する。そうでなければ何もしない。 */
    suspend fun restore(context: Context, taskId: Long) {
        val task = AppDatabase.getInstance(context).taskDao().getById(taskId) ?: return
        if (!shouldShow(task)) return
        if (ReminderNotifier.showTaskNotification(context, task, silent = true)) cancelIfStale(context, task)
    }

    /**
     * 通知の表示とタスクの完了・削除・編集が並行した場合、完了側の消去の後に表示してしまうと常駐通知が
     * 残り続ける。表示した直後にDBを読み直し、もう表示すべきでなければ消す。
     */
    suspend fun cancelIfStale(context: Context, shown: Task) {
        if (!isEnabled(shown)) return
        val latest = AppDatabase.getInstance(context).taskDao().getById(shown.id)
        if (latest == null || !shouldShow(latest)) cancel(context, shown.id)
    }

    /**
     * タスクの編集後の同期。表示すべき状態なら新しい内容で表示し直し、常駐設定だったタスクが
     * 表示すべきでなくなった場合(期限を未来へ変更・期限なし・「通常」へ変更)は消す。
     */
    suspend fun syncAfterEdit(context: Context, before: Task, after: Task) {
        if (shouldShow(after)) {
            restore(context, after.id)
        } else if (isEnabled(before) || isEnabled(after)) {
            cancel(context, after.id)
        }
    }

    /**
     * 全タスクの常駐通知を同期する。端末の再起動・アプリの更新後や、強制停止・通知の権限変更等で消えていた
     * 通知の復元用。表示中のものは[repostActive]がtrue(バックアップのインポート直後)の場合のみ表示し直す。
     */
    suspend fun syncAll(context: Context, repostActive: Boolean = false) {
        val notificationManager =
            context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        // 先に表示中の一覧を取得してからDBを読む(逆順だと、間に新しく表示された通知を誤って消しうるため)。
        val activeIds = activePersistentIds(notificationManager)
        val targets = AppDatabase.getInstance(context).taskDao().getPendingWithDueDate().filter { shouldShow(it) }
        val targetIds = targets.map { it.id.toInt() }.toSet()
        (activeIds - targetIds).forEach { id ->
            NotificationManagerCompat.from(context).cancel(ReminderScheduler.NOTIFICATION_TAG_DUE, id)
        }
        targets.forEach { task ->
            // 直前に期限が到来して音ありで表示された通知を無音の再表示で上書きしないよう、1件ごとに確認し直す。
            if (repostActive || task.id.toInt() !in activePersistentIds(notificationManager)) {
                restore(context, task.id)
            }
        }
    }

    private fun activePersistentIds(notificationManager: NotificationManager): Set<Int> =
        notificationManager.activeNotifications
            .filter {
                it.tag == ReminderScheduler.NOTIFICATION_TAG_DUE &&
                    (it.notification.flags and Notification.FLAG_ONGOING_EVENT) != 0
            }
            .map { it.id }
            .toSet()

    private fun cancel(context: Context, taskId: Long) {
        NotificationManagerCompat.from(context).cancel(ReminderScheduler.NOTIFICATION_TAG_DUE, taskId.toInt())
    }
}
