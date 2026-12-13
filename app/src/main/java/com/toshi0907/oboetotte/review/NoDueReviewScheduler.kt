package com.toshi0907.oboetotte.review

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.toshi0907.oboetotte.notification.ReminderScheduler
import java.time.DayOfWeek
import java.time.ZonedDateTime
import java.time.temporal.TemporalAdjusters

/**
 * 期限なしタスクの週次見直し通知([NoDueReviewReceiver])のアラーム管理。指定した曜日・時刻に
 * なるべく正確に届けるため、期限日時リマインダー([ReminderScheduler])と同じく[AlarmManager]を使い、
 * 発火のたびに[NoDueReviewReceiver]が翌週分を[schedule]し直す(1回きりのアラームを毎週立て直す方式)。
 * 「アラームとリマインダー」の権限が無い場合は、正確なアラームの代わりに不正確なアラーム
 * ([AlarmManager.setAndAllowWhileIdle])で予約する(多少遅れても届く方を優先する)。
 *
 * 呼び出し元: 設定変更時([com.toshi0907.oboetotte.TaskViewModel])・アプリ起動時
 * ([com.toshi0907.oboetotte.MainActivity]。強制停止等でアラームが消えた場合の保険)・
 * 端末再起動時([com.toshi0907.oboetotte.notification.BootReceiver])。
 */
object NoDueReviewScheduler {
    /** 早めに発火した場合でも同じ週に二重に通知しないよう、次回時刻はこの分だけ先の時点から探す。 */
    private const val RESCHEDULE_MARGIN_SECONDS = 60L

    /** 設定が有効なら次回の見直し時刻にアラームを予約し、無効ならキャンセルする。 */
    fun schedule(context: Context) {
        if (!NoDueReviewSettings.isEnabled(context)) {
            cancel(context)
            return
        }
        val triggerAt = nextTriggerAt(
            now = ZonedDateTime.now().plusSeconds(RESCHEDULE_MARGIN_SECONDS),
            dayOfWeek = NoDueReviewSettings.getDayOfWeek(context),
            hour = NoDueReviewSettings.getHour(context),
            minute = NoDueReviewSettings.getMinute(context)
        ).toInstant().toEpochMilli()
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pendingIntent = pendingIntent(context)
        if (ReminderScheduler.canScheduleExactAlarms(context)) {
            alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pendingIntent)
        } else {
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pendingIntent)
        }
    }

    fun cancel(context: Context) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        alarmManager.cancel(pendingIntent(context))
    }

    /**
     * [now]より後で最初に訪れる[dayOfWeek]の[hour]:[minute]。[now]と同じ曜日でも、その時刻を
     * 既に過ぎていれば(ちょうど同時刻を含む)翌週分を返す。
     */
    fun nextTriggerAt(now: ZonedDateTime, dayOfWeek: DayOfWeek, hour: Int, minute: Int): ZonedDateTime {
        val candidate = now.with(TemporalAdjusters.nextOrSame(dayOfWeek))
            .withHour(hour)
            .withMinute(minute)
            .withSecond(0)
            .withNano(0)
        return if (candidate.isAfter(now)) candidate else candidate.plusWeeks(1)
    }

    // 宛先コンポーネントが専用のReceiverのため、他のPendingIntentとリクエストコードが一致しても衝突しない。
    private fun pendingIntent(context: Context): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            0,
            Intent(context, NoDueReviewReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
}
