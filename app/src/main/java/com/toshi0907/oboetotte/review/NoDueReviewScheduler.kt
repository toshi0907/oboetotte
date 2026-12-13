package com.toshi0907.oboetotte.review

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.util.Log
import com.toshi0907.oboetotte.notification.ReminderScheduler
import java.time.DayOfWeek
import java.time.LocalTime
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
 *
 * 公開メソッドはすべて[lock]で直列化する。発火した回の「処理済みか」の判定と次回時刻の保存(回の確保)を
 * [claimOccurrence]で1つの排他区間にまとめ、起動時の[ensureScheduled]や同時に届いた別の発火と
 * 交互に実行されて同じ回を二重に通知しないようにする。
 */
object NoDueReviewScheduler {
    /** 発火後の再予約で同じ回を二重に予約しないよう、次回時刻はこの分だけ先の時点から探す。 */
    private const val RESCHEDULE_MARGIN_SECONDS = 60L

    /** 保存済みの発火時刻を過ぎていても、この時間以内であれば取りこぼした回として直ちに配信する。 */
    private const val MISSED_GRACE_MILLIS = 24L * 60 * 60 * 1000

    // 受信処理(Dispatchers.IO)・起動時(メインスレッド)・設定変更など、同一プロセス内の複数スレッドから
    // 呼ばれるため、保存済みの次回時刻の読み書きとアラームの予約を排他する。
    private val lock = Any()

    private const val TAG = "NoDueReview"

    /**
     * 設定変更時・端末の時刻/タイムゾーン変更時に呼ぶ。現在時刻から次回の発火時刻を計算し直して予約する
     * (無効ならキャンセルする)。
     */
    fun reschedule(context: Context) = synchronized(lock) {
        scheduleNext(context, ZonedDateTime.now())
    }

    /**
     * [NoDueReviewReceiver]が発火直後(通知処理の前)に呼ぶ。今回の発火が未処理の回であれば、翌週分を
     * 予約・保存して回を確保し`true`を返す(呼び出し元は通知する)。先行する発火が既に確保済みの回の重複
     * ([isHandled])であれば、保存済みの次回時刻でアラームを予約し直すだけで`false`を返す(通知しない)。
     * 判定と確保を同じ排他区間で行うため、起動時の[ensureScheduled]が古い時刻を読んで即時配信を予約した
     * 場合や、発火が重なった場合でも、通知するのは1回だけになる。
     */
    fun claimOccurrence(context: Context): Boolean = synchronized(lock) {
        val stored = NoDueReviewSettings.getNextTriggerAt(context)
        if (isHandled(stored, System.currentTimeMillis())) {
            // 重複。アラームの立て直しに失敗しても(権限の取り消し等)、通知しないという判定は変わらない。
            runCatching {
                if (NoDueReviewSettings.isEnabled(context)) setAlarm(context, stored!!) else cancel(context)
            }.onFailure { Log.w(TAG, "見直し通知のアラームの立て直しに失敗しました", it) }
            false
        } else if (!NoDueReviewSettings.isEnabled(context)) {
            // 無効化されていれば確保せずキャンセルのみ行い、通知させない(後から再度有効化されても、
            // 確保していない発火が通知を出すことはない)。
            runCatching { cancel(context) }
                .onFailure { Log.w(TAG, "見直し通知のアラームのキャンセルに失敗しました", it) }
            false
        } else {
            val triggerAt = computeNextTriggerAt(context, ZonedDateTime.now().plusSeconds(RESCHEDULE_MARGIN_SECONDS))
            // 確保(次回時刻の保存)はアラームの予約より先に同期的に書き込む。
            if (!NoDueReviewSettings.setNextTriggerAt(context, triggerAt, sync = true)) {
                // 永続化に失敗した場合は確保できていないため通知しない。commit()はメモリ上の値を先に
                // 更新するため、元の(過ぎた)時刻に戻して、次回のアプリ起動時のensureScheduledによる
                // 即時配信で今回の回をやり直せるようにする。アラームは翌週分を予約しておく。
                Log.w(TAG, "見直し通知の次回時刻の保存に失敗したため、今回の通知を見送ります")
                NoDueReviewSettings.setNextTriggerAt(context, stored)
                runCatching { setAlarm(context, triggerAt) }
                    .onFailure { Log.w(TAG, "見直し通知の翌週分の予約に失敗しました", it) }
                false
            } else {
                // 確保は済んでいるため、アラームの予約に失敗しても今回の回は通知する
                // (次回はアプリ起動時のensureScheduledで立て直す)。
                runCatching { setAlarm(context, triggerAt) }
                    .onFailure { Log.w(TAG, "見直し通知の翌週分の予約に失敗しました", it) }
                true
            }
        }
    }

    /**
     * 保存済みの次回時刻[storedNextTriggerAt]がまだ来ていなければ、今回の発火は先行する発火が確保済みの回の
     * 重複とみなす。正規の発火は予約時刻以降にしか起きないため、正規の回で`true`になることはない。
     */
    fun isHandled(storedNextTriggerAt: Long?, nowMillis: Long): Boolean =
        storedNextTriggerAt != null && storedNextTriggerAt > nowMillis

    /**
     * アプリ起動時・端末再起動時に呼ぶ保険。保存済みの発火時刻が未来ならその時刻で予約し直し、
     * 過ぎていれば(端末の電源断や配信遅延で未配信)[MISSED_GRACE_MILLIS]以内なら直ちに配信、
     * それより古ければ次回分を計算し直す。
     */
    fun ensureScheduled(context: Context): Unit = synchronized(lock) {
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

    fun cancel(context: Context): Unit = synchronized(lock) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        alarmManager.cancel(pendingIntent(context))
        NoDueReviewSettings.setNextTriggerAt(context, null)
    }

    private fun scheduleNext(context: Context, from: ZonedDateTime) {
        if (!NoDueReviewSettings.isEnabled(context)) {
            cancel(context)
            return
        }
        val triggerAt = computeNextTriggerAt(context, from)
        NoDueReviewSettings.setNextTriggerAt(context, triggerAt)
        setAlarm(context, triggerAt)
    }

    private fun computeNextTriggerAt(context: Context, from: ZonedDateTime): Long =
        nextTriggerAt(
            now = from,
            dayOfWeek = NoDueReviewSettings.getDayOfWeek(context),
            hour = NoDueReviewSettings.getHour(context),
            minute = NoDueReviewSettings.getMinute(context)
        ).toInstant().toEpochMilli()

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
        // 夏時間の切り替えで存在しない時刻に当たった週の補正結果を翌週に持ち越さないよう、
        // 候補は毎回「日付+設定時刻」からタイムゾーンを解決して組み立てる。
        val time = LocalTime.of(hour, minute)
        val date = now.toLocalDate().with(TemporalAdjusters.nextOrSame(dayOfWeek))
        val candidate = ZonedDateTime.of(date, time, now.zone)
        return if (candidate.isAfter(now)) candidate else ZonedDateTime.of(date.plusWeeks(1), time, now.zone)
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
