package com.toshi0907.oboetotte.review

import android.content.Context
import android.content.SharedPreferences
import java.time.DayOfWeek

/**
 * 期限なしタスクの週次見直し通知の設定(有効/無効・曜日・時刻)をSharedPreferencesで永続化する。
 * 既定は無効・日曜20:00(有効にした時点の初期値もこの値)。曜日は[DayOfWeek.getValue]
 * (月曜=1〜日曜=7)で保存する。
 */
object NoDueReviewSettings {
    val DEFAULT_DAY_OF_WEEK: DayOfWeek = DayOfWeek.SUNDAY
    const val DEFAULT_HOUR = 20
    const val DEFAULT_MINUTE = 0

    private const val PREFS_NAME = "no_due_review_settings"
    private const val KEY_ENABLED = "enabled"
    private const val KEY_DAY_OF_WEEK = "day_of_week"
    private const val KEY_HOUR = "hour"
    private const val KEY_MINUTE = "minute"
    private const val KEY_NEXT_TRIGGER_AT = "next_trigger_at"

    private fun prefs(context: Context): SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun isEnabled(context: Context): Boolean = prefs(context).getBoolean(KEY_ENABLED, false)

    fun setEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_ENABLED, enabled).apply()
    }

    fun getDayOfWeek(context: Context): DayOfWeek {
        val value = prefs(context).getInt(KEY_DAY_OF_WEEK, DEFAULT_DAY_OF_WEEK.value)
        return if (value in 1..7) DayOfWeek.of(value) else DEFAULT_DAY_OF_WEEK
    }

    fun setDayOfWeek(context: Context, dayOfWeek: DayOfWeek) {
        prefs(context).edit().putInt(KEY_DAY_OF_WEEK, dayOfWeek.value).apply()
    }

    fun getHour(context: Context): Int = prefs(context).getInt(KEY_HOUR, DEFAULT_HOUR).coerceIn(0, 23)

    fun getMinute(context: Context): Int = prefs(context).getInt(KEY_MINUTE, DEFAULT_MINUTE).coerceIn(0, 59)

    fun setTime(context: Context, hour: Int, minute: Int) {
        prefs(context).edit()
            .putInt(KEY_HOUR, hour.coerceIn(0, 23))
            .putInt(KEY_MINUTE, minute.coerceIn(0, 59))
            .apply()
    }

    /** [NoDueReviewScheduler]が予約中の次回発火時刻(エポックミリ秒)。未予約なら`null`。 */
    fun getNextTriggerAt(context: Context): Long? =
        prefs(context).let { if (it.contains(KEY_NEXT_TRIGGER_AT)) it.getLong(KEY_NEXT_TRIGGER_AT, 0L) else null }

    /**
     * [sync]が`true`なら同期的に書き込み(`commit()`)、その成否を返す。回の確保
     * ([NoDueReviewScheduler.claimOccurrence]、`Dispatchers.IO`上の受信処理)の直後にプロセスが終了しても
     * 確保が失われないようにするため。メインスレッドから呼ばれる起動時・設定変更時は`false`(`apply()`。
     * メモリ上の値は即時に反映されるため同一プロセス内の判定には影響しない)で、常に`true`を返す。
     */
    fun setNextTriggerAt(context: Context, triggerAt: Long?, sync: Boolean = false): Boolean {
        val editor = prefs(context).edit().apply {
            if (triggerAt == null) remove(KEY_NEXT_TRIGGER_AT) else putLong(KEY_NEXT_TRIGGER_AT, triggerAt)
        }
        return if (sync) editor.commit() else { editor.apply(); true }
    }
}

/** 曜日の1文字の日本語表記(月〜日)。見直し通知の設定画面・操作ログで使う。 */
val DayOfWeek.japaneseLabel: String
    get() = when (this) {
        DayOfWeek.MONDAY -> "月"
        DayOfWeek.TUESDAY -> "火"
        DayOfWeek.WEDNESDAY -> "水"
        DayOfWeek.THURSDAY -> "木"
        DayOfWeek.FRIDAY -> "金"
        DayOfWeek.SATURDAY -> "土"
        DayOfWeek.SUNDAY -> "日"
    }
