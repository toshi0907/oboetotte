package com.toshi0907.oboetotte.notification

import android.app.PendingIntent
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.util.Log
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import com.toshi0907.oboetotte.attachment.AttachmentStorage
import com.toshi0907.oboetotte.data.AppDatabase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 通知の「添付を開く」ボタンから起動する、画面を持たない透明なActivity。最新の添付ファイルを外部アプリで開いて
 * すぐ終了する。通知の表示後に添付が追加・削除されても(保持件数による自動削除を含む)その時点の最新のファイルを
 * 開けるよう、開くファイルは通知の組み立て時ではなくタップ時に決める。
 */
class OpenAttachmentActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val groupId = intent.getLongExtra(EXTRA_ATTACHMENT_GROUP_ID, -1L)
        lifecycleScope.launch {
            openLatest(groupId)
            finish()
        }
    }

    private suspend fun openLatest(groupId: Long) {
        try {
            val attachment = withContext(Dispatchers.IO) {
                AppDatabase.getInstance(applicationContext).taskAttachmentDao().getLatestForTask(groupId)
                    ?.takeIf { AttachmentStorage.file(applicationContext, it.storedFileName).exists() }
            }
            if (attachment == null) {
                showToast("添付ファイルが見つかりません")
                return
            }
            startActivity(
                AttachmentStorage.openIntent(this, attachment).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: ActivityNotFoundException) {
            showToast("開けるアプリが見つかりません")
        } catch (e: Exception) {
            Log.w(TAG, "通知から添付ファイルを開けませんでした", e)
            showToast("添付ファイルを開けませんでした")
        }
    }

    private fun showToast(message: String) {
        Toast.makeText(applicationContext, message, Toast.LENGTH_SHORT).show()
    }

    companion object {
        private const val TAG = "OpenAttachmentActivity"
        private const val EXTRA_ATTACHMENT_GROUP_ID = "attachment_group_id"

        /**
         * [groupId]はタスクの`attachmentGroupId()`。[PendingIntent]の同一性にはextrasが含まれず、リクエストコードは
         * Intに切り詰められるため、グループ同士を確実に区別できるようdataにも[groupId]を含める(宛先の指定には使わない)。
         */
        fun pendingIntent(context: Context, groupId: Long): PendingIntent {
            val intent = Intent(context, OpenAttachmentActivity::class.java).apply {
                data = Uri.parse("oboetotte://attachment-group/$groupId")
                putExtra(EXTRA_ATTACHMENT_GROUP_ID, groupId)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            return PendingIntent.getActivity(
                context,
                groupId.toInt(),
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }
    }
}
