package com.toshi0907.oboetotte.holiday

import android.content.Context
import android.content.SharedPreferences
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDate

/**
 * 日本の祝日データ(繰り返しタスクの「祝日をスキップ」用)の取得と端末内キャッシュ。
 * 祝日は外部API(holidays-jp、内閣府の公開データ由来で前年〜翌年の3年分を返す)から取得し、
 * SharedPreferencesにISO-8601の`yyyy-MM-dd`をカンマ区切りで保存する。取得は
 * [HolidaySyncScheduler]による週1回の定期実行と、設定画面の手動更新で行う。未取得・取得失敗時は
 * 前回のキャッシュを使い、キャッシュに無い日付は祝日でないものとして扱う(スキップしない)。
 * 詳細はdocs/architecture/repeat-tasks.md。
 */
object HolidayCalendar {
    private const val API_URL = "https://holidays-jp.github.io/api/v1/date.json"
    private const val PREFS_NAME = "holiday_calendar"
    private const val KEY_DATES = "dates"
    private const val KEY_FETCHED_AT = "fetched_at"
    private val DATE_KEY_REGEX = Regex("\"(\\d{4}-\\d{2}-\\d{2})\"\\s*:")

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    // 完了処理・カレンダー表示のたびに文字列を解釈し直さないよう、保存値ごとに解釈結果を保持する。
    @Volatile
    private var cached: Pair<String, Set<LocalDate>>? = null

    /** キャッシュ済みの祝日。未取得なら空。 */
    fun getHolidays(context: Context): Set<LocalDate> {
        val raw = prefs(context).getString(KEY_DATES, null) ?: return emptySet()
        cached?.let { (key, value) -> if (key == raw) return value }
        val parsed = parseStored(raw)
        cached = raw to parsed
        return parsed
    }

    /** 祝日データを最後に取得できた時刻(epoch millis)。未取得ならnull。 */
    fun getFetchedAt(context: Context): Long? =
        prefs(context).getLong(KEY_FETCHED_AT, -1L).takeIf { it >= 0L }

    /**
     * APIから祝日を取得してキャッシュを更新する。成功したらtrue。ブロッキングI/Oを行うため、
     * 呼び出し元が`Dispatchers.IO`上で呼び出すこと。取得に失敗した場合や結果が空の場合は
     * キャッシュを変更しない。
     */
    fun refresh(context: Context): Boolean {
        val dates = try {
            parseApiResponse(fetch(API_URL))
        } catch (e: Exception) {
            return false
        }
        if (dates.isEmpty()) return false
        prefs(context).edit()
            .putString(KEY_DATES, formatStored(dates))
            .putLong(KEY_FETCHED_AT, System.currentTimeMillis())
            .apply()
        return true
    }

    /**
     * 取得時刻の変更をリッスンする(定期実行による更新を設定画面に反映する用途)。SharedPreferencesは
     * リスナーを弱参照でしか保持しないため、呼び出し元は[listener]をフィールド等で保持し続けること。
     */
    fun addChangeListener(context: Context, listener: SharedPreferences.OnSharedPreferenceChangeListener) {
        prefs(context).registerOnSharedPreferenceChangeListener(listener)
    }

    fun removeChangeListener(context: Context, listener: SharedPreferences.OnSharedPreferenceChangeListener) {
        prefs(context).unregisterOnSharedPreferenceChangeListener(listener)
    }

    /**
     * APIのレスポンス(`{"2026-01-01": "元日", ...}`)から日付のキーだけを取り出す。名前は使わないため、
     * JSONライブラリに頼らず(JVMユニットテストで検証できるよう)キーのパターンだけを抽出する。
     */
    internal fun parseApiResponse(body: String): Set<LocalDate> =
        DATE_KEY_REGEX.findAll(body)
            .mapNotNull { runCatching { LocalDate.parse(it.groupValues[1]) }.getOrNull() }
            .toSet()

    internal fun parseStored(raw: String): Set<LocalDate> =
        raw.split(",")
            .mapNotNull { runCatching { LocalDate.parse(it.trim()) }.getOrNull() }
            .toSet()

    internal fun formatStored(dates: Set<LocalDate>): String = dates.sorted().joinToString(",")

    private fun fetch(url: String): String {
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.setRequestProperty("User-Agent", "oboetotte-holiday-calendar")
        connection.connectTimeout = 10_000
        connection.readTimeout = 10_000
        try {
            if (connection.responseCode !in 200..299) throw java.io.IOException("HTTP ${connection.responseCode}")
            return connection.inputStream.use { it.bufferedReader().readText() }
        } finally {
            connection.disconnect()
        }
    }
}
