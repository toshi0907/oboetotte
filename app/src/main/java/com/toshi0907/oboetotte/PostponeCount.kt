package com.toshi0907.oboetotte

import android.content.Context
import android.content.SharedPreferences
import com.toshi0907.oboetotte.data.Task
import java.time.Instant
import java.time.ZoneId

/**
 * 先送り回数(Issue #159)の強調表示の閾値をSharedPreferencesで永続化する。先送り回数がこの値以上のタスクは
 * 一覧の行・詳細画面で「↷N」を強調表示する(詳細はdocs/architecture/postpone-count.md)。
 */
object PostponeCountSettings {
    private const val PREFS_NAME = "postpone_count_settings"
    private const val KEY_HIGHLIGHT_THRESHOLD = "highlight_threshold"
    const val DEFAULT_HIGHLIGHT_THRESHOLD = 5
    const val MIN_HIGHLIGHT_THRESHOLD = 1
    const val MAX_HIGHLIGHT_THRESHOLD = 99

    private fun prefs(context: Context): SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun getHighlightThreshold(context: Context): Int =
        prefs(context).getInt(KEY_HIGHLIGHT_THRESHOLD, DEFAULT_HIGHLIGHT_THRESHOLD)
            .coerceIn(MIN_HIGHLIGHT_THRESHOLD, MAX_HIGHLIGHT_THRESHOLD)

    fun setHighlightThreshold(context: Context, threshold: Int) {
        prefs(context).edit()
            .putInt(KEY_HIGHLIGHT_THRESHOLD, threshold.coerceIn(MIN_HIGHLIGHT_THRESHOLD, MAX_HIGHLIGHT_THRESHOLD))
            .apply()
    }
}

/**
 * 期限を[newDueAt]へ変更した後の先送り回数(Issue #159)。未完了で期限のあるタスクの期限を後ろへずらした場合のみ
 * 1増やす(前倒し・期限の追加/削除・完了済みタスクの変更は数えない)。
 */
fun Task.postponeCountAfterDueChange(newDueAt: Long?): Int {
    val oldDueAt = dueAt
    // バックアップから取り込んだ極端な値でも桁あふれしないよう、Intの上限で止める。
    return if (!isDone && oldDueAt != null && newDueAt != null && newDueAt > oldDueAt &&
        postponeCount < Int.MAX_VALUE
    ) {
        postponeCount + 1
    } else {
        postponeCount
    }
}

/**
 * 編集の保存時に先送り回数を数えるか(Issue #159)。不定期([RepeatRule.CUSTOM_DATES])では、日付の追加・削除に伴い
 * 期限が予定日の先頭へ付け替えられるため、期限の日付が変わらず時刻だけを後ろへずらした場合のみ数える。
 */
fun isPostponeCountedForEdit(
    oldDueAt: Long?,
    newDueAt: Long?,
    repeatRule: String?,
    zone: ZoneId = ZoneId.systemDefault()
): Boolean {
    if (repeatRule != RepeatRule.CUSTOM_DATES) return true
    if (oldDueAt == null || newDueAt == null) return false
    return Instant.ofEpochMilli(oldDueAt).atZone(zone).toLocalDate() ==
        Instant.ofEpochMilli(newDueAt).atZone(zone).toLocalDate()
}

/** 先送り回数の表示「↷N」。0回、または期限が無い(後から期限を外した)場合は表示しないためnull。 */
fun Task.postponeCountLabel(): String? =
    postponeCount.takeIf { it > 0 && dueAt != null }?.let { "↷$it" }

/** 先送り回数が強調表示の閾値([threshold]、設定画面で変更)以上か。 */
fun Task.isPostponeHighlighted(threshold: Int): Boolean = postponeCount > 0 && postponeCount >= threshold
