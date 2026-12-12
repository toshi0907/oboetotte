package com.toshi0907.oboetotte.holiday

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

/**
 * 祝日データ([HolidayCalendar])の週1回の定期更新。`MainActivity`が起動のたびに[ensureScheduled]を
 * 呼ぶが、既に動作中なら何もしない([ExistingPeriodicWorkPolicy.KEEP])。ネットワーク接続が無い間は
 * [NetworkType.CONNECTED]制約によりWorkManagerが実行を保留する。
 */
object HolidaySyncScheduler {
    private const val WORK_NAME = "holiday_calendar_sync_periodic"
    private const val INTERVAL_DAYS = 7L

    fun ensureScheduled(context: Context) {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()
        val request = PeriodicWorkRequestBuilder<HolidaySyncWorker>(INTERVAL_DAYS, TimeUnit.DAYS)
            .setConstraints(constraints)
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            WORK_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            request
        )
    }
}

/** [HolidaySyncScheduler]から起動され、祝日データを取得し直す。失敗時はWorkManagerの再試行に任せる。 */
class HolidaySyncWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val ok = withContext(Dispatchers.IO) { HolidayCalendar.refresh(applicationContext) }
        return if (ok) Result.success() else Result.retry()
    }
}
