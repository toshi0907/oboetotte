package com.toshi0907.oboetotte.data

import java.util.Locale

/**
 * タグの色のパレット(Issue #180)。[TaskTag.color]には[name]を保存し、背景の明暗に応じて
 * [lightArgb](明るい背景用の濃い色)/[darkArgb](暗い背景用の淡い色)を使い分ける。
 */
enum class TagColorPreset(val label: String, val lightArgb: Int, val darkArgb: Int) {
    RED("赤", 0xFFC62828.toInt(), 0xFFEF9A9A.toInt()),
    ORANGE("オレンジ", 0xFFB84300.toInt(), 0xFFFFB074.toInt()),
    YELLOW("黄", 0xFF7D5F00.toInt(), 0xFFFFD54F.toInt()),
    GREEN("緑", 0xFF2E7D32.toInt(), 0xFF8FD68A.toInt()),
    TEAL("青緑", 0xFF00756A.toInt(), 0xFF80CBC4.toInt()),
    CYAN("水色", 0xFF006F8A.toInt(), 0xFF80DEEA.toInt()),
    BLUE("青", 0xFF1565C0.toInt(), 0xFF90CAF9.toInt()),
    PURPLE("紫", 0xFF6A1B9A.toInt(), 0xFFCE93D8.toInt()),
    PINK("ピンク", 0xFFAD1457.toInt(), 0xFFF48FB1.toInt()),
    BROWN("茶", 0xFF6D4C41.toInt(), 0xFFBCAAA4.toInt())
}

/**
 * [TaskTag.color]の値の解釈。値は`null`(色なし)・[TagColorPreset.name]・`#RRGGBB`(自由指定)のいずれか。
 */
object TagColors {
    private val CUSTOM_PATTERN = Regex("#[0-9A-Fa-f]{6}")

    /** 保存できる正規の形式にする。インポートしたファイル等の解釈できない値は`null`(色なし)。 */
    fun normalize(value: String?): String? = when {
        value == null -> null
        TagColorPreset.entries.any { it.name == value } -> value
        CUSTOM_PATTERN.matches(value) -> value.uppercase(Locale.ROOT)
        else -> null
    }

    /** RGB値(下位24bit)を自由指定の色の形式(`#RRGGBB`)にする。 */
    fun custom(rgb: Int): String = String.format(Locale.ROOT, "#%06X", rgb and 0xFFFFFF)

    /** 表示に使うARGB値。自由指定の色は背景の明暗によらず指定どおり。色なし・解釈できない値は`null`。 */
    fun resolve(value: String?, darkTheme: Boolean): Int? {
        val normalized = normalize(value) ?: return null
        val preset = TagColorPreset.entries.find { it.name == normalized }
            ?: return normalized.drop(1).toInt(16) or 0xFF000000.toInt()
        return if (darkTheme) preset.darkArgb else preset.lightArgb
    }

    /** 操作ログ・読み上げ用の色の名前。 */
    fun label(value: String?): String {
        val normalized = normalize(value) ?: return "色なし"
        return TagColorPreset.entries.find { it.name == normalized }?.label ?: normalized
    }
}
