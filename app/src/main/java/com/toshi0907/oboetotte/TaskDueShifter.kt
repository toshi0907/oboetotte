package com.toshi0907.oboetotte

import android.content.Context
import androidx.core.app.NotificationManagerCompat
import com.toshi0907.oboetotte.data.AppDatabase
import com.toshi0907.oboetotte.data.Task
import com.toshi0907.oboetotte.data.attachmentGroupId
import com.toshi0907.oboetotte.notification.PersistentReminder
import com.toshi0907.oboetotte.notification.ReminderScheduler
import com.toshi0907.oboetotte.oplog.OperationLogger
import com.toshi0907.oboetotte.oplog.describeTaskChanges
import com.toshi0907.oboetotte.oplog.logLabel
import com.toshi0907.oboetotte.widget.refreshTaskWidget
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * 詳細画面のリスケ([RescheduleOption])・ワンタップ延期([PostponeOption])と、通知のスヌーズ画面からの延期で
 * 共通の「期限だけを書き換える」処理(docs/architecture/task-reschedule.md)。アプリ内と通知の両経路から
 * 呼ばれるため、プロセス全体で1つの[Mutex]により読み込み→書き込みを直列化し、連打による二重加算を防ぐ。
 */
object TaskDueShifter {
    /** 期限の書き換えを直列化する。編集の保存([TaskViewModel.updateTask])も先送り回数の上書きを防ぐため共有する。 */
    val mutex = Mutex()

    /**
     * [snapshot](ボタンを押した時点の表示上のタスク)の期限を[newDueAt]で計算した値へ変更する。DBの最新値が
     * 完了済み・期限なし・[snapshot]と期限が食い違う(既に変更済み等)・リスケ対象外([canReschedule]がfalse)の
     * 場合、[newDueAt]がnullを返した場合は何もしない。更新できた場合のみ通知の再登録・表示済み期限日時通知の消去・
     * 操作ログ([action]、経路[source])・ウィジェット再描画を行い、trueを返す。呼び出し元(通知のダイアログの
     * Activity等)が途中で破棄されても、期限の更新後に通知の再登録が漏れないよう[NonCancellable]で実行する。
     */
    suspend fun shift(
        context: Context,
        snapshot: Task,
        source: String,
        action: String,
        newDueAt: (Task) -> Long?
    ): Boolean = withContext(NonCancellable) { shiftLocked(context, snapshot, source, action, newDueAt) }

    private suspend fun shiftLocked(
        context: Context,
        snapshot: Task,
        source: String,
        action: String,
        newDueAt: (Task) -> Long?
    ): Boolean = mutex.withLock {
        val appContext = context.applicationContext
        val taskDao = AppDatabase.getInstance(appContext).taskDao()
        val current = taskDao.getById(snapshot.id) ?: return@withLock false
        val oldDueAt = current.dueAt ?: return@withLock false
        if (current.isDone || oldDueAt != snapshot.dueAt || !current.canReschedule()) return@withLock false
        val target = newDueAt(current) ?: return@withLock false
        if (target == oldDueAt) return@withLock false
        // 読み込み後に完了・編集された場合に古い値で上書きしないよう、条件付きで期限だけを更新する。
        val updatedRows = taskDao.reschedule(
            taskId = current.id,
            expectedDueAt = oldDueAt,
            expectedRepeatRule = current.repeatRule,
            newDueAt = target
        )
        if (updatedRows == 0) return@withLock false
        val updated = current.copy(dueAt = target, postponeCount = current.postponeCountAfterDueChange(target))
        // 読み込みから更新までの間に編集(オートスヌーズ設定等、期限以外の変更)が挟まった場合に古い
        // スナップショットで通知を登録しないよう、更新後の最新値を読み直してから再登録する。
        val saved = taskDao.getById(current.id) ?: updated
        ReminderScheduler.schedule(appContext, saved)
        // 表示済みの期限日時通知は期限変更後は古い内容になるため消去する(位置情報の通知は残す)。
        NotificationManagerCompat.from(appContext)
            .cancel(ReminderScheduler.NOTIFICATION_TAG_DUE, current.id.toInt())
        // リスケ後の期限もまだ過去であれば、常駐通知は新しい期限の内容で表示し続ける。
        PersistentReminder.restore(appContext, current.id)
        val changes = describeTaskChanges(
            before = current,
            after = updated,
            listNames = emptyMap(),
            patternNames = emptyMap()
        )
        OperationLogger.logAsync(
            appContext,
            source,
            action,
            "${current.logLabel()} ${changes.joinToString("、")}",
            current.attachmentGroupId()
        )
        refreshTaskWidget(appContext)
        true
    }
}
