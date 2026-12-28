package com.toshi0907.oboetotte

import android.content.Context
import android.content.SharedPreferences

/**
 * カレンダー表示に関する設定をSharedPreferencesで永続化する。
 * 繰り返しタスクの将来の予定(「↻」)の非表示は既定で無効(詳細はdocs/architecture/calendar-view.md)。
 */
object CalendarSettings {
    private const val PREFS_NAME = "calendar_settings"
    private const val KEY_HIDE_PROJECTED = "hide_projected"

    private fun prefs(context: Context): SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun isProjectedHidden(context: Context): Boolean = prefs(context).getBoolean(KEY_HIDE_PROJECTED, false)

    fun setProjectedHidden(context: Context, hidden: Boolean) {
        prefs(context).edit().putBoolean(KEY_HIDE_PROJECTED, hidden).apply()
    }
}
