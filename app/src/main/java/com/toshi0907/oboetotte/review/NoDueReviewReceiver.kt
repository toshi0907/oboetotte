package com.toshi0907.oboetotte.review

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.toshi0907.oboetotte.MainActivity
import com.toshi0907.oboetotte.R
import com.toshi0907.oboetotte.data.AppDatabase
import com.toshi0907.oboetotte.data.NotificationLog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * [NoDueReviewScheduler]が予約した週次アラームを受け、期限なし・未完了のトップレベルタスクが
 * 1件以上あれば見直しを促す通知を表示する(0件なら通知しない)。通知のタップで
 * [MainActivity.noDueReviewIntent]により「期限なし」フィルタのみを適用したタスク一覧を開く。
 * 件数・成否にかかわらず、通知処理の前に翌週分のアラームを予約し直す(今回の回の確保を兼ねる)。
 */
class NoDueReviewReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                // 通知処理の前に、処理済みかの判定と翌週分の予約(今回の回の確保)を排他的にまとめて行う。
                // 処理済みの回の重複(起動時の立て直しや別の発火と競合した場合)であれば通知しない。
                val claimed = try {
                    NoDueReviewScheduler.claimOccurrence(context)
                } catch (e: Exception) {
                    // 予約に失敗しても今回の回の通知は行う(次回はアプリ起動時のensureScheduledで立て直す)。
                    Log.w(TAG, "期限なしタスクの見直し通知の再予約に失敗しました", e)
                    true
                }
                if (claimed) notifyIfNeeded(context)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // DBの入れ替え中(インポート等)の失敗でプロセスを落とさない。
                Log.w(TAG, "期限なしタスクの見直し通知に失敗しました", e)
            } finally {
                pendingResult.finish()
            }
        }
    }

    private suspend fun notifyIfNeeded(context: Context) {
        if (NoDueReviewSettings.isEnabled(context)) {
            val db = AppDatabase.getInstance(context)
            val count = db.taskDao().countPendingTopLevelWithoutDueDate()
            // 件数の取得中に設定で無効化された場合は通知しない。
            if (count > 0 && NoDueReviewSettings.isEnabled(context) && showNotification(context, count)) {
                db.notificationLogDao().insertAndTrim(
                    NotificationLog(
                        triggeredAt = System.currentTimeMillis(),
                        taskTitle = "期限なしタスクの見直し(${count}件)",
                        triggerCondition = "週次の見直し"
                    )
                )
            }
        }
    }

    /** @return 実際に[NotificationManagerCompat.notify]を呼んだかどうか。 */
    private fun showNotification(context: Context, count: Int): Boolean {
        val notificationManager =
            context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "期限なしタスクの見直し",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "期限なしのタスクを週1回まとめて見直すための通知"
            }
            notificationManager.createNotificationChannel(channel)
        }

        val contentIntent = PendingIntent.getActivity(
            context,
            0,
            MainActivity.noDueReviewIntent(context),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("期限なしタスクの見直し")
            .setContentText("期限なしのタスクが${count}件あります。タップして見直しましょう")
            .setAutoCancel(true)
            .setContentIntent(contentIntent)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ActivityCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            return false
        }
        val notifier = NotificationManagerCompat.from(context)
        val channelBlocked =
            notificationManager.getNotificationChannel(CHANNEL_ID)?.importance ==
                NotificationManager.IMPORTANCE_NONE
        if (!notifier.areNotificationsEnabled() || channelBlocked) return false

        notifier.notify(NOTIFICATION_TAG, NOTIFICATION_ID, notification)
        return true
    }

    companion object {
        private const val TAG = "NoDueReview"
        private const val CHANNEL_ID = "no_due_review"

        // タスクの通知(タグ付き・ID=taskId)と衝突しないよう専用のタグを付ける。
        private const val NOTIFICATION_TAG = "no_due_review"
        private const val NOTIFICATION_ID = 1
    }
}
