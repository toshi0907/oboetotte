package com.toshi0907.oboetotte.backup

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.toshi0907.oboetotte.oplog.OperationLogSource

/**
 * [CloudBackupScheduler]から毎日1回起動され、[CloudBackupRunner]でクラウド自動バックアップを
 * 実行する。設定が無効化されている場合は何もしない(スケジュール自体は[CloudBackupScheduler.cancel]
 * で止めるが、無効化直後にキューに残っていた実行が来てしまうケースの保険)。
 */
class CloudBackupWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        if (!CloudBackupSettings.isEnabled(applicationContext)) return Result.success()
        // 匿名化バックアップは定期実行1回につき最初の試行でのみ作成する(通常バックアップの失敗による
        // 再試行のたびに作成すると、保持件数の枠を同じ日のファイルで使い切ってしまうため)。通常バック
        // アップより先に行うのは、匿名化側の処理中にワーカーが停止・再実行された場合に、成功済みの
        // 通常バックアップを重複して作成しないようにするため(再実行時は匿名化側を省いて通常のみ行う)。
        if (runAttemptCount == 0) {
            CloudBackupRunner.runAnonymizedIfEnabled(applicationContext, OperationLogSource.AUTO)
        }
        val succeeded = CloudBackupRunner.run(applicationContext, OperationLogSource.AUTO)
        return when {
            succeeded -> Result.success()
            // 保存先のプロバイダやネットワークの一時的な不調で失敗した場合に、次の定期実行
            // (24時間後)まで待たずにWorkManagerのバックオフ(CloudBackupSchedulerで指定)で
            // 時間を置いて再試行する。恒久的な失敗(権限の失効等)で無限に再試行し続けないよう、
            // 回数に上限を設ける。
            runAttemptCount < MAX_RETRY_COUNT -> Result.retry()
            else -> Result.failure()
        }
    }

    private companion object {
        const val MAX_RETRY_COUNT = 3
    }
}
