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
 * 発火のたびに[NoDueReviewReceiver]が翌週分を予約し直す(1回きりのアラームを毎週立て直す方式)。
 * 「アラームとリマインダー」の権限が無い場合は、正確なアラームの代わりに不正確なアラーム
 * ([AlarmManager.setAndAllowWhileIdle])で予約する(多少遅れても届く方を優先する)。
 *
 * 予約した発火時刻は[NoDueReviewSettings.setNextTriggerAt]に保存しておき、アプリ起動時・端末再起動時の
 * [ensureScheduled]はその時刻のまま予約し直す(起動のたびに次回時刻を計算し直すと、発火直前・
 * 発火時刻を過ぎたが配信が遅れている間に起動した場合に、今週分を翌週分で上書きして取りこぼすため)。
 */
object NoDueReviewScheduler {
    /** 発火後の再予約で同じ回を二重に予約しないよう、次回時刻はこの分だけ先の時点から探す。 */
    private const val RESCHEDULE_MARGIN_SECONDS = 60L

    /** 保存済みの発火時刻を過ぎていても、この時間以内であれば取りこぼした回として直ちに配信する。 */
    private const val MISSED_GRACE_MILLIS = 24L * 60 * 60 * 1000

    /**
     * 設定変更時・端末の時刻/タイムゾーン変更時に呼ぶ。現在時刻から次回の発火時刻を計算し直して予約する
     * (無効ならキャンセルする)。
     */
    fun reschedule(context: Context) {
        scheduleNext(context, ZonedDateTime.now())
    }

    /** [NoDueReviewReceiver]が発火後に呼ぶ。翌週分を予約する。 */
    fun scheduleAfterFired(context: Context) {
        scheduleNext(context, ZonedDateTime.now().plusSeconds(RESCHEDULE_MARGIN_SECONDS))
    }

    /**
     * アプリ起動時・端末再起動時に呼ぶ保険。保存済みの発火時刻が未来ならその時刻で予約し直し、
     * 過ぎていれば(端末の電源断や配信遅延で未配信)[MISSED_GRACE_MILLIS]以内なら直ちに配信、
     * それより古ければ次回分を計算し直す。
     */
    fun ensureScheduled(context: Context) {
        if (!NoDueReviewSettings.isEnabled(context)) {
            cancel(context)
            return
        }
        val stored = NoDueReviewSettings.getNextTriggerAt(context)
        val nowMillis = System.currentTimeMillis()
        when {
            stored == null -> reschedule(context)
            stored > nowMillis -> setAlarm(context, stored)
            nowMillis - stored <= MISSED_GRACE_MILLIS -> setAlarm(context, nowMillis)
            else -> reschedule(context)
        }
    }

    fun cancel(context: Context) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        alarmManager.cancel(pendingIntent(context))
        NoDueReviewSettings.setNextTriggerAt(context, null)
    }

    private fun scheduleNext(context: Context, from: ZonedDateTime) {
        if (!NoDueReviewSettings.isEnabled(context)) {
            cancel(context)
            return
        }
        val triggerAt = nextTriggerAt(
            now = from,
            dayOfWeek = NoDueReviewSettings.getDayOfWeek(context),
            hour = NoDueReviewSettings.getHour(context),
            minute = NoDueReviewSettings.getMinute(context)
        ).toInstant().toEpochMilli()
        NoDueReviewSettings.setNextTriggerAt(context, triggerAt)
        setAlarm(context, triggerAt)
    }

    private fun setAlarm(context: Context, triggerAt: Long) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pendingIntent = pendingIntent(context)
        if (ReminderScheduler.canScheduleExactAlarms(context)) {
            alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pendingIntent)
        } else {
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pendingIntent)
        }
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
