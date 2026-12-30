package com.toshi0907.oboetotte.notification

import android.content.Context
import androidx.core.app.NotificationCompat
import com.toshi0907.oboetotte.R
import com.toshi0907.oboetotte.data.AppDatabase
import com.toshi0907.oboetotte.data.Task
import com.toshi0907.oboetotte.data.attachmentGroupId

/**
 * 期限日時通知・位置情報通知に共通の「開く」系ボタン。通知のボタンは実質3個までのため、
 * リンク→添付ファイルの優先順で1つだけ表示する。
 */
sealed interface NotificationOpenAction {
    /** 「リンクを開く」。 */
    data class Link(val url: String) : NotificationOpenAction

    /** 「添付を開く」。開くファイル(最新の添付)はタップ時に[OpenAttachmentActivity]が決める。 */
    data class Attachment(val attachmentGroupId: Long) : NotificationOpenAction

    companion object {
        /** [task]の通知に表示するボタンを返す。リンクも添付ファイルも無ければnull。 */
        suspend fun forTask(context: Context, task: Task): NotificationOpenAction? =
            select(task.url, task.attachmentGroupId()) { groupId ->
                AppDatabase.getInstance(context).taskAttachmentDao().getLatestForTask(groupId) != null
            }

        internal inline fun select(
            url: String?,
            attachmentGroupId: Long,
            hasAttachment: (Long) -> Boolean
        ): NotificationOpenAction? = when {
            !url.isNullOrBlank() -> Link(url)
            hasAttachment(attachmentGroupId) -> Attachment(attachmentGroupId)
            else -> null
        }
    }
}

/** [openAction]のボタンを追加する。nullなら何もしない。 */
internal fun NotificationCompat.Builder.addOpenAction(
    context: Context,
    taskId: Long,
    openAction: NotificationOpenAction?
): NotificationCompat.Builder = when (openAction) {
    is NotificationOpenAction.Link -> addAction(
        R.drawable.ic_notification,
        "リンクを開く",
        ReminderScheduler.openUrlPendingIntent(context, taskId, openAction.url)
    )
    is NotificationOpenAction.Attachment -> addAction(
        R.drawable.ic_notification,
        "添付を開く",
        OpenAttachmentActivity.pendingIntent(context, openAction.attachmentGroupId)
    )
    null -> this
}
