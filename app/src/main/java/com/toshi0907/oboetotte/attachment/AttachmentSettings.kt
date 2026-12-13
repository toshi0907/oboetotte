package com.toshi0907.oboetotte.attachment

import android.content.Context
import android.content.SharedPreferences

/**
 * 添付ファイルに関する設定(Issue #160)をSharedPreferencesで永続化する。
 * 画像の縮小保存([ImageCompressor])は既定で有効。
 */
object AttachmentSettings {
    private const val PREFS_NAME = "attachment_settings"
    private const val KEY_COMPRESS_IMAGES = "compress_images"

    private fun prefs(context: Context): SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun isCompressImagesEnabled(context: Context): Boolean = prefs(context).getBoolean(KEY_COMPRESS_IMAGES, true)

    fun setCompressImagesEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_COMPRESS_IMAGES, enabled).apply()
    }
}
