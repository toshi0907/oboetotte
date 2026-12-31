package com.toshi0907.oboetotte.calendarsync

import android.content.Context
import android.content.SharedPreferences
import java.io.File
import java.util.UUID

/**
 * 直近の同期の結果。[UNCONFIRMED_EVENTS]は、書き込んだ予定が残っているものの、目印が失われ内容も変わっていて
 * このアプリの予定と確認できず、手を付けなかったものがあることを表す(それ以外の同期は完了している)。
 */
enum class CalendarSyncResult { SUCCESS, UNCONFIRMED_EVENTS, PERMISSION_DENIED, CALENDAR_UNAVAILABLE, FAILED }

/** 書き込み先に選べるカレンダー。[ownerAccount]と[accountName]は、IDが別のカレンダーを指していないかの照合に使う。 */
data class WritableCalendar(
    val id: Long,
    val name: String,
    val accountName: String,
    val ownerAccount: String
) {
    val label: String get() = if (accountName.isBlank() || accountName == name) name else "$name($accountName)"
}

/** 設定画面に表示するカレンダー同期の状態。 */
data class CalendarSyncState(
    val enabled: Boolean = false,
    val calendarId: Long? = null,
    val calendarLabel: String? = null,
    /** 無効にした後、作成済みの予定の削除がまだ終わっていないか。 */
    val cleanupPending: Boolean = false,
    val lastSyncedAt: Long? = null,
    val lastResult: CalendarSyncResult? = null,
    val consentShown: Boolean = false
)

/**
 * カレンダー同期の設定をSharedPreferencesで永続化する(既定は無効)。
 *
 * カレンダーのID・予定のIDは端末固有のため、Androidの自動バックアップや機種変更で別端末へ復元された設定を
 * そのまま使うと、無関係なカレンダー・予定を操作しかねない。バックアップ対象外の領域(noBackupFilesDir)に
 * 置いたID([installId])と設定側のIDが一致しない場合は、復元された設定とみなして破棄し、無効に戻す。
 */
object CalendarSyncSettings {
    private const val PREFS_NAME = "calendar_sync_settings"
    private const val INSTALL_ID_FILE = "calendar_sync_install_id"
    private const val KEY_INSTALL_ID = "install_id"
    private const val KEY_ENABLED = "enabled"
    private const val KEY_CALENDAR_ID = "calendar_id"
    private const val KEY_CALENDAR_NAME = "calendar_name"
    private const val KEY_CALENDAR_ACCOUNT = "calendar_account"
    private const val KEY_CALENDAR_OWNER = "calendar_owner"
    private const val KEY_CLEANUP_PENDING = "cleanup_pending"
    private const val KEY_LAST_SYNCED_AT = "last_synced_at"
    private const val KEY_LAST_RESULT = "last_result"
    private const val KEY_CONSENT_SHOWN = "consent_shown"

    @Volatile
    private var restoreChecked = false

    private fun prefs(context: Context): SharedPreferences {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (!restoreChecked) {
            synchronized(this) {
                if (!restoreChecked) {
                    val savedId = prefs.getString(KEY_INSTALL_ID, null)
                    if (savedId != null && savedId != readInstallIdFile(context)) prefs.edit().clear().commit()
                    restoreChecked = true
                }
            }
        }
        return prefs
    }

    private fun installIdFile(context: Context) = File(context.noBackupFilesDir, INSTALL_ID_FILE)

    private fun readInstallIdFile(context: Context): String? =
        installIdFile(context).takeIf { it.exists() }?.readText()?.trim()?.ifEmpty { null }

    /** このインストールを表すID。一度も有効化していなければnull。 */
    fun installId(context: Context): String? = prefs(context).getString(KEY_INSTALL_ID, null)

    fun isEnabled(context: Context): Boolean = prefs(context).getBoolean(KEY_ENABLED, false)

    fun isCleanupPending(context: Context): Boolean = prefs(context).getBoolean(KEY_CLEANUP_PENDING, false)

    fun setCleanupDone(context: Context) {
        prefs(context).edit().putBoolean(KEY_CLEANUP_PENDING, false).apply()
    }

    fun setConsentShown(context: Context) {
        prefs(context).edit().putBoolean(KEY_CONSENT_SHOWN, true).apply()
    }

    fun getCalendar(context: Context): WritableCalendar? {
        val prefs = prefs(context)
        if (!prefs.contains(KEY_CALENDAR_ID)) return null
        return WritableCalendar(
            id = prefs.getLong(KEY_CALENDAR_ID, 0),
            name = prefs.getString(KEY_CALENDAR_NAME, null).orEmpty(),
            accountName = prefs.getString(KEY_CALENDAR_ACCOUNT, null).orEmpty(),
            ownerAccount = prefs.getString(KEY_CALENDAR_OWNER, null).orEmpty()
        )
    }

    /** 書き込み先を[calendar]にして同期を有効にする。 */
    fun enable(context: Context, calendar: WritableCalendar) {
        val prefs = prefs(context)
        val id = readInstallIdFile(context)
            ?: UUID.randomUUID().toString().also { installIdFile(context).writeText(it) }
        prefs.edit()
            .putString(KEY_INSTALL_ID, id)
            .putBoolean(KEY_ENABLED, true)
            .putLong(KEY_CALENDAR_ID, calendar.id)
            .putString(KEY_CALENDAR_NAME, calendar.name)
            .putString(KEY_CALENDAR_ACCOUNT, calendar.accountName)
            .putString(KEY_CALENDAR_OWNER, calendar.ownerAccount)
            .putBoolean(KEY_CLEANUP_PENDING, false)
            .remove(KEY_LAST_RESULT)
            .apply()
    }

    /** 同期を無効にし、作成済みの予定の削除を次回の[CalendarSync.sync]に任せる。 */
    fun disable(context: Context) {
        prefs(context).edit()
            .putBoolean(KEY_ENABLED, false)
            .putBoolean(KEY_CLEANUP_PENDING, true)
            .remove(KEY_LAST_RESULT)
            .apply()
    }

    fun recordResult(context: Context, result: CalendarSyncResult) {
        prefs(context).edit().apply {
            putString(KEY_LAST_RESULT, result.name)
            if (result == CalendarSyncResult.SUCCESS) putLong(KEY_LAST_SYNCED_AT, System.currentTimeMillis())
        }.apply()
    }

    fun getState(context: Context): CalendarSyncState {
        val prefs = prefs(context)
        val calendar = getCalendar(context)
        return CalendarSyncState(
            enabled = isEnabled(context),
            calendarId = calendar?.id,
            calendarLabel = calendar?.label,
            cleanupPending = isCleanupPending(context),
            lastSyncedAt = prefs.getLong(KEY_LAST_SYNCED_AT, 0L).takeIf { it > 0 },
            lastResult = prefs.getString(KEY_LAST_RESULT, null)
                ?.let { name -> CalendarSyncResult.entries.firstOrNull { it.name == name } },
            consentShown = prefs.getBoolean(KEY_CONSENT_SHOWN, false)
        )
    }

    fun addChangeListener(context: Context, listener: SharedPreferences.OnSharedPreferenceChangeListener) {
        prefs(context).registerOnSharedPreferenceChangeListener(listener)
    }

    fun removeChangeListener(context: Context, listener: SharedPreferences.OnSharedPreferenceChangeListener) {
        prefs(context).unregisterOnSharedPreferenceChangeListener(listener)
    }
}
