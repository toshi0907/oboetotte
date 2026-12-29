package com.toshi0907.oboetotte.notification

import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.util.Log
import androidx.core.app.NotificationManagerCompat
import com.toshi0907.oboetotte.data.AppDatabase
import com.toshi0907.oboetotte.data.Task
import com.toshi0907.oboetotte.data.attachmentGroupId
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * 常駐通知([Task.persistentNotification])の表示状態の同期を担う。「常駐設定・未完了・期限到来済み」の
 * タスクの期限日時通知は常に表示されているべき、という条件だけで判定し、表示状態自体は保存しない。
 * 最初の表示とスヌーズ後の再通知(音あり)は[ReminderReceiver]が行い、ここでは無音での再表示・消去のみを行う。
 * 詳細はdocs/architecture/persistent-notification.md。
 */
object PersistentReminder {
    /**
     * タスクの読み込みから通知の表示・消去までを直列化する([ReminderReceiver]の音ありの表示とも共有)。
     * 並行した編集・復元のうち、古い内容での表示や消去が新しい内容の通知を上書きしないようにするため。
     */
    private val mutex = Mutex()

    /** 通知の表示後にDBとの突き合わせだけが漏れないよう、呼び出し元の画面が破棄されても最後まで実行する。 */
    private suspend fun <T> serialized(block: suspend () -> T): T =
        withContext(NonCancellable) { mutex.withLock { block() } }

    /** 通知のみタスクは表示と同時に完了するため、常駐の対象外とする。 */
    fun isEnabled(task: Task): Boolean = task.persistentNotification && !task.notifyOnlyMode

    /** [now]の時点で[task]の常駐通知が表示されているべきか。 */
    fun shouldShow(task: Task, now: Long = System.currentTimeMillis()): Boolean =
        isEnabled(task) && !task.isDone && task.dueAt != null && task.dueAt <= now

    /** 表示されているべきであれば、DBの最新の内容で無音で(再)表示する。そうでなければ何もしない。 */
    suspend fun restore(context: Context, taskId: Long) = serialized { restoreLocked(context, taskId) }

    private suspend fun restoreLocked(context: Context, taskId: Long) {
        val task = AppDatabase.getInstance(context).taskDao().getById(taskId) ?: return
        if (!shouldShow(task)) return
        if (ReminderNotifier.showTaskNotification(context, task, silent = true)) cancelIfStale(context, task)
    }

    /**
     * アラームの発火時に、未完了の[taskId]の期限日時通知(通常の通知も含む)を音ありで表示する。
     * 表示できた場合はそのタスクを、タスクが無い・完了済み・表示できなかった場合はnullを返す。
     */
    suspend fun showFromAlarm(context: Context, taskId: Long): Task? = serialized {
        val task = AppDatabase.getInstance(context).taskDao().getById(taskId)
        if (task == null || task.isDone || !ReminderNotifier.showTaskNotification(context, task)) {
            null
        } else {
            cancelIfStale(context, task)
            task
        }
    }

    /**
     * 通知の表示とタスクの完了・削除・編集が並行した場合、完了側の消去の後に表示してしまうと常駐通知が
     * 残り続ける(完了側は[mutex]を取らない)。表示した直後にDBを読み直し、もう表示すべきでなければ消す。
     */
    private suspend fun cancelIfStale(context: Context, shown: Task) {
        if (!isEnabled(shown)) return
        val latest = AppDatabase.getInstance(context).taskDao().getById(shown.id)
        if (latest == null || !shouldShow(latest)) cancel(context, shown.id)
    }

    /**
     * タスクの編集後の同期。表示すべき状態なら新しい内容で表示し直し、常駐設定だったタスクが
     * 表示すべきでなくなった場合(期限を未来へ変更・期限なし・「通常」へ変更)は消す。
     */
    suspend fun syncAfterEdit(context: Context, before: Task, after: Task) = serialized {
        // 続けて編集されていた場合に古い内容で消さないよう、DBの最新の状態で判定する。
        val latest = AppDatabase.getInstance(context).taskDao().getById(after.id) ?: after
        if (shouldShow(latest)) {
            restoreLocked(context, latest.id)
        } else if (isEnabled(before) || isEnabled(after)) {
            cancel(context, latest.id)
        }
    }

    /**
     * 添付ファイルの追加・削除後に、[groupId]を`attachmentGroupId()`として持つタスクの常駐通知を無音で表示し直し、
     * 「添付を開く」ボタンの有無を反映する。[syncAll]と同じく、失敗してもログに残すのみで例外は投げない。
     */
    suspend fun syncAfterAttachmentChange(context: Context, groupId: Long) {
        try {
            serialized {
                AppDatabase.getInstance(context).taskDao().getPendingWithDueDate()
                    .filter { it.attachmentGroupId() == groupId && shouldShow(it) }
                    .forEach { restoreLocked(context, it.id) }
            }
        } catch (e: Exception) {
            Log.w("PersistentReminder", "添付ファイル変更後の常駐通知の同期に失敗しました", e)
        }
    }

    /**
     * 全タスクの常駐通知を同期する。端末の再起動・アプリの更新後や、強制停止・通知の権限変更等で消えていた
     * 通知の復元用。表示中のものは[repostActive]がtrue(バックアップのインポート直後)の場合のみ表示し直す。
     * 補助的な処理のため、失敗してもログに残すのみで例外は投げない(アプリの起動・インポートの結果表示・
     * 位置情報リマインダーの再登録等、呼び出し元の処理を巻き込まないため)。
     */
    suspend fun syncAll(context: Context, repostActive: Boolean = false) {
        try {
            serialized { syncAllLocked(context, repostActive) }
        } catch (e: Exception) {
            Log.w("PersistentReminder", "常駐通知の同期に失敗しました", e)
        }
    }

    private suspend fun syncAllLocked(context: Context, repostActive: Boolean) {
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
                restoreLocked(context, task.id)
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
