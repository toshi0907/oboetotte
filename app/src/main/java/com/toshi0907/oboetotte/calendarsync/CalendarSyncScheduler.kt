package com.toshi0907.oboetotte.calendarsync

import android.content.Context
import android.util.Log
import androidx.room.InvalidationTracker
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.Operation
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit

/** [CalendarSync]の実行を予約する。 */
object CalendarSyncScheduler {
    private const val WORK_NAME = "calendar_sync"
    private const val PERIODIC_WORK_NAME = "calendar_sync_periodic"
    // 連続した変更(一括のリスケ等)をまとめて1回で反映するための待ち時間。
    private const val CHANGE_DELAY_SECONDS = 2L

    /**
     * 同期を1回予約する。予約済み・実行中の同期は置き換える([CalendarSync.sync]は途中で中断されず、
     * 新しい同期はその完了を待ってから始まるため、実行中に起きた変更も取りこぼさない)。
     */
    fun requestSync(context: Context, delaySeconds: Long = 0): Operation {
        val request = OneTimeWorkRequestBuilder<CalendarSyncWorker>()
            .setInitialDelay(delaySeconds, TimeUnit.SECONDS)
            .build()
        return WorkManager.getInstance(context).enqueueUniqueWork(WORK_NAME, ExistingWorkPolicy.REPLACE, request)
    }

    /**
     * アプリの起動時・設定変更時に呼ぶ。同期を1回予約し、有効なら取りこぼしやカレンダー側の編集・削除を補う
     * 1日1回の定期実行も登録する(登録済みならそのまま)。無効なら定期実行を止める。
     */
    fun ensureScheduled(context: Context) {
        val enabled = CalendarSyncSettings.isEnabled(context)
        if (enabled) {
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                PERIODIC_WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<CalendarSyncWorker>(1, TimeUnit.DAYS).build()
            )
        } else {
            WorkManager.getInstance(context).cancelUniqueWork(PERIODIC_WORK_NAME)
        }
        if (enabled || CalendarSyncSettings.isCleanupPending(context)) requestSync(context)
    }

    /** タスク・タグ・端末の時刻の変更に伴う同期の予約。同期が無効なら何もせずnullを返す。 */
    fun requestSyncIfEnabled(context: Context): Operation? =
        if (CalendarSyncSettings.isEnabled(context)) requestSync(context, CHANGE_DELAY_SECONDS) else null
}

/**
 * タスク・タグのテーブルの変更を監視して同期を予約する。タスクを書き換える箇所(画面・通知・共有・自動削除・
 * インポート等)ごとに呼び出す方式だと漏れが生じるため、Roomの変更通知でまとめて拾う。
 */
class CalendarSyncObserver(private val context: Context) : InvalidationTracker.Observer("tasks", "task_tags") {
    override fun onInvalidated(tables: Set<String>) {
        try {
            CalendarSyncScheduler.requestSyncIfEnabled(context)
        } catch (e: Exception) {
            // 予約に失敗しても、タスクの操作自体には影響させない(1日1回の定期実行で補う)。
            Log.e("CalendarSync", "カレンダー同期の予約に失敗しました", e)
        }
    }
}

class CalendarSyncWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = when (CalendarSync.sync(applicationContext)) {
        // 権限・書き込み先の問題は再試行しても直らないため、設定画面の表示に任せて終える。
        CalendarSyncResult.FAILED -> if (runAttemptCount < MAX_RETRIES) Result.retry() else Result.failure()
        else -> Result.success()
    }

    private companion object {
        const val MAX_RETRIES = 3
    }
}
