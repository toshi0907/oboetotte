package com.toshi0907.oboetotte.notification

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.toshi0907.oboetotte.MainActivity
import com.toshi0907.oboetotte.R
import com.toshi0907.oboetotte.data.AppDatabase
import com.toshi0907.oboetotte.data.Task
import com.toshi0907.oboetotte.data.VibrationPattern
import com.toshi0907.oboetotte.data.attachmentGroupId
import com.toshi0907.oboetotte.data.titleWithTags
import kotlinx.coroutines.flow.first

/**
 * 期限日時通知の通知チャンネル・通知そのものの組み立てを担う。[ReminderReceiver](アラーム発火時)と
 * [PersistentReminder](常駐通知の無音での再表示)から呼ばれる。
 */
object ReminderNotifier {
    const val CHANNEL_ID = "task_reminders"
    private const val CHANNEL_NAME = "リマインダー"
    const val TEST_NOTIFICATION_ID = -1L

    /** [task]の期限日時通知を表示する。戻り値・[silent]は[showNotification]と同じ。 */
    suspend fun showTaskNotification(context: Context, task: Task, silent: Boolean = false): Boolean {
        val db = AppDatabase.getInstance(context)
        // パターンが削除済み等で見つからない場合は、通常のチャンネル(標準バイブレーション)で通知する。
        val vibrationPattern = task.vibrationPatternId?.let { db.vibrationPatternDao().getById(it) }
        return showNotification(
            context,
            task.id,
            // 先頭にタグ名を付ける(例: `[太郎] 買い物`)。
            task.titleWithTags(db.taskTagDao().getAll().first()),
            showTaskActions = !task.notifyOnlyMode,
            openAction = NotificationOpenAction.forTask(context, task),
            dueAt = task.dueAt,
            vibrationPattern = vibrationPattern,
            persistent = PersistentReminder.isEnabled(task),
            silent = silent
        )
    }

    /**
     * [task]と同じ繰り返しシリーズの、完了済みの回の期限日時通知を消す。通知のみタスクは完了後も通知を残し、
     * 回ごとに通知IDが異なるため、消さないと回を重ねるたびに通知が溜まり続ける。
     */
    suspend fun cancelCompletedInstances(context: Context, task: Task) {
        val notificationManager =
            context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val taskDao = AppDatabase.getInstance(context).taskDao()
        notificationManager.activeNotifications
            .filter { it.tag == ReminderScheduler.NOTIFICATION_TAG_DUE && it.id != task.id.toInt() }
            .forEach { active ->
                val other = taskDao.getById(active.id.toLong()) ?: return@forEach
                if (other.isDone && other.attachmentGroupId() == task.attachmentGroupId()) {
                    notificationManager.cancel(active.tag, active.id)
                }
            }
    }

    /**
     * @param persistent trueなら常駐通知([PersistentReminder])として、本体タップ・スワイプで消えない通知にする。
     * @param silent trueなら音・バイブレーション・画面上部のポップアップ無しで表示する(常駐通知の再表示用)。
     * @return 実際に[NotificationManagerCompat.notify]を呼んだかどうか。権限が無い、通知が
     * 無効化されている、このチャンネルの重要度が`IMPORTANCE_NONE`のいずれかであれば`false`。
     */
    fun showNotification(
        context: Context,
        notificationId: Long,
        title: String,
        showTaskActions: Boolean,
        openAction: NotificationOpenAction?,
        dueAt: Long?,
        vibrationPattern: VibrationPattern?,
        persistent: Boolean = false,
        silent: Boolean = false
    ): Boolean {
        val notificationManager =
            context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        var channelId = CHANNEL_ID
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                CHANNEL_NAME,
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "タスクの期限リマインダー通知"
            }
            notificationManager.createNotificationChannel(channel)
            if (vibrationPattern != null) {
                // チャンネル標準のバイブレーションとパターンが重ならないよう、バイブ無効の専用チャンネルに投稿する。
                channelId = VibrationPatternPlayer.ensureCustomVibrationChannel(
                    notificationManager,
                    CHANNEL_ID,
                    CHANNEL_NAME
                )
            }
        }

        // タスクの通知はタップでそのタスクの詳細ダイアログを開く。テスト通知はタスクに紐づかないため
        // アプリを開くだけにする。
        val openIntent = if (notificationId == TEST_NOTIFICATION_ID) {
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
        } else {
            MainActivity.openTaskIntent(context, notificationId)
        }
        val contentIntent = PendingIntent.getActivity(
            context,
            notificationId.toInt(),
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("リマインダー")
            .setContentText(title)
            .setAutoCancel(!persistent)
            .setOngoing(persistent)
            .setSilent(silent)
            .setContentIntent(contentIntent)
            .setPriority(NotificationCompat.PRIORITY_HIGH)

        if (persistent) {
            // Android 14以降はsetOngoingの通知もユーザーがスワイプで消せるため、消されたら再表示する。
            builder.setDeleteIntent(PersistentReminderDismissReceiver.pendingIntent(context, notificationId))
        }

        if (showTaskActions && dueAt != null) {
            // dueAtはスケジュール済みのアラームが発火した場合は常に非nullのはず
            // (ReminderScheduler.scheduleはdueAtがnullなら通知自体をスケジュールしない)だが、
            // 万一nullであれば「完了」ボタンの期限突き合わせができないため、安全側に倒して
            // このボタン自体を出さない(スヌーズボタンは引き続き表示する)。
            builder.addAction(
                R.drawable.ic_notification,
                "完了",
                ReminderScheduler.completePendingIntent(context, notificationId, dueAt)
            )
        }
        if (showTaskActions) {
            builder.addAction(
                R.drawable.ic_notification,
                "スヌーズ",
                ReminderScheduler.snoozePickerPendingIntent(context, notificationId)
            )
        }
        builder.addOpenAction(context, notificationId, openAction)
        val notification = builder.build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ActivityCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            return false
        }
        // POST_NOTIFICATIONS権限があっても、通知自体が無効化されている、またはこのチャンネルの
        // 重要度がIMPORTANCE_NONEの場合はnotify()を呼んでも実際には表示されない
        // (update/AppUpdateNotifier.showNotificationと同じ確認方法)。通知のみタスクは
        // この戻り値を見て実際に表示できた場合のみ自動完了するため、ここで確実に弾く。
        val notifier = NotificationManagerCompat.from(context)
        // パターン用の専用チャンネルに投稿する場合も、ユーザーが元のチャンネル(リマインダー)を
        // 無効化していれば、その設定を尊重して表示しない。
        val channelBlocked = listOf(CHANNEL_ID, channelId).distinct().any {
            notificationManager.getNotificationChannel(it)?.importance == NotificationManager.IMPORTANCE_NONE
        }
        if (!notifier.areNotificationsEnabled() || channelBlocked) {
            return false
        }
        notifier.notify(ReminderScheduler.NOTIFICATION_TAG_DUE, notificationId.toInt(), notification)
        if (!silent) vibrationPattern?.let { VibrationPatternPlayer.play(context, it) }
        return true
    }
}
