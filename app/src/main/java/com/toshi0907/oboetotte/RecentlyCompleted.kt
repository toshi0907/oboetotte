package com.toshi0907.oboetotte

import android.content.Context
import android.content.SharedPreferences
import com.toshi0907.oboetotte.data.Task

/**
 * 「完了済みを表示」がオフでも、完了直後のタスクをメイン画面の一覧に表示し続ける時間(分)を
 * SharedPreferencesで永続化する。0分なら完了後すぐ非表示にする
 * (詳細はdocs/architecture/task-list-screen.md)。
 */
object RecentlyCompletedSettings {
    const val MIN_VISIBLE_MINUTES = 0
    const val MAX_VISIBLE_MINUTES = 1440
    const val DEFAULT_VISIBLE_MINUTES = 10

    private const val PREFS_NAME = "recently_completed_settings"
    private const val KEY_VISIBLE_MINUTES = "visible_minutes"

    private fun prefs(context: Context): SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun getVisibleMinutes(context: Context): Int =
        prefs(context).getInt(KEY_VISIBLE_MINUTES, DEFAULT_VISIBLE_MINUTES)
            .coerceIn(MIN_VISIBLE_MINUTES, MAX_VISIBLE_MINUTES)

    /** [minutes]は[MIN_VISIBLE_MINUTES]〜[MAX_VISIBLE_MINUTES]の範囲に丸めてから保存する。 */
    fun setVisibleMinutes(context: Context, minutes: Int) {
        prefs(context).edit()
            .putInt(KEY_VISIBLE_MINUTES, minutes.coerceIn(MIN_VISIBLE_MINUTES, MAX_VISIBLE_MINUTES))
            .apply()
    }
}

/**
 * 完了から[visibleMinutes]分以内か。未完了のタスク・完了日時の無いタスクはfalse。
 * 端末の時計が戻されて完了日時が未来になったタスクも、いつまでも残らないようfalseとする。
 */
fun Task.isRecentlyCompleted(nowMillis: Long, visibleMinutes: Int): Boolean {
    val completed = completedAt ?: return false
    return isDone && nowMillis - completed in 0L until visibleMinutes * 60_000L
}
