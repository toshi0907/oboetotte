package com.toshi0907.oboetotte.notification

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.work.await
import com.toshi0907.oboetotte.calendarsync.CalendarSyncScheduler
import com.toshi0907.oboetotte.data.AppDatabase
import com.toshi0907.oboetotte.review.NoDueReviewScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class BootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED -> onBootCompleted(context)
            // 期限なしタスクの週次見直し通知は「曜日・時刻」の設定から絶対時刻を求めて予約しているため、
            // 端末の時刻・タイムゾーンが変わったら計算し直す(期限日時のアラームはdueAtが絶対時刻のため不要)。
            Intent.ACTION_TIMEZONE_CHANGED, Intent.ACTION_TIME_CHANGED -> {
                NoDueReviewScheduler.reschedule(context)
                // カレンダーの終日予定の日付とタイトルの時刻は、端末のタイムゾーンで求めているため書き直す。
                // 予約が保存される前にプロセスが終了しないよう、完了を待つ。
                val pendingResult = goAsync()
                CoroutineScope(Dispatchers.IO).launch {
                    try {
                        CalendarSyncScheduler.requestSyncIfEnabled(context)?.await()
                    } catch (e: Exception) {
                        Log.w("BootReceiver", "カレンダー同期の予約に失敗しました", e)
                    } finally {
                        pendingResult.finish()
                    }
                }
            }
            // アプリ更新直後は、アプリを開くまで連続追跡サービスが動かず位置情報リマインダーが
            // 止まったままになるため、ここで再開する(旧バージョンで登録したジオフェンスの一括解除も
            // reconcileAll内で行われる)。期限日時のアラームは更新を越えて保持されるため触らない。
            // 常駐通知は更新で消えていれば表示し直す。
            Intent.ACTION_MY_PACKAGE_REPLACED -> {
                val pendingResult = goAsync()
                CoroutineScope(Dispatchers.IO).launch {
                    try {
                        PersistentReminder.syncAll(context)
                        LocationReminderManager.reconcileAll(context)
                    } finally {
                        pendingResult.finish()
                    }
                }
            }
        }
    }

    private fun onBootCompleted(context: Context) {
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                // 期限なしタスクの週次見直し通知のアラームも再起動で消えるため、保存済みの発火時刻で
                // 立て直す(無効ならキャンセルのみ)。他の再登録の失敗に巻き込まれないよう先に単独で行う。
                try {
                    NoDueReviewScheduler.ensureScheduled(context)
                } catch (e: Exception) {
                    Log.w("BootReceiver", "期限なしタスクの見直し通知の再予約に失敗しました", e)
                }
                val taskDao = AppDatabase.getInstance(context).taskDao()
                taskDao.getPendingWithDueDate().forEach { task -> ReminderScheduler.schedule(context, task) }
                // 再起動で消えた常駐通知を無音で表示し直す。
                PersistentReminder.syncAll(context)
                taskDao.getPendingWithLocation().forEach { task -> LocationReminderManager.register(context, task) }
            } finally {
                pendingResult.finish()
            }
        }
    }
}
