package com.toshi0907.oboetotte.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

class TagColorsTest {
    @Test
    fun normalize_acceptsPresetsAndHexOnly() {
        assertEquals("RED", TagColors.normalize("RED"))
        assertEquals("#12ABEF", TagColors.normalize("#12abef"))
        listOf(null, "", "red", "#12345", "#1234567", "#GGGGGG", "12ABEF", "#12ABEF\n").forEach {
            assertNull(it, TagColors.normalize(it))
        }
    }

    @Test
    fun resolve_presetDependsOnThemeAndCustomDoesNot() {
        assertEquals(TagColorPreset.RED.lightArgb, TagColors.resolve("RED", darkTheme = false))
        assertEquals(TagColorPreset.RED.darkArgb, TagColors.resolve("RED", darkTheme = true))
        assertEquals(0xFF0000FF.toInt(), TagColors.resolve("#0000FF", darkTheme = false))
        assertEquals(0xFF0000FF.toInt(), TagColors.resolve("#0000FF", darkTheme = true))
        assertNull(TagColors.resolve(null, darkTheme = false))
        assertNull(TagColors.resolve("unknown", darkTheme = false))
    }

    @Test
    fun custom_dropsAlphaAndPads() {
        assertEquals("#00000A", TagColors.custom(0xFF00000A.toInt()))
    }

    @Test
    fun label() {
        assertEquals("赤", TagColors.label("RED"))
        assertEquals("#12ABEF", TagColors.label("#12ABEF"))
        assertEquals("色なし", TagColors.label(null))
    }

    /** パレットの色は、白・黒の背景(ウィジェットの背景色)で文字として読めるコントラスト(4.5:1)を保つ。 */
    @Test
    fun presets_areReadable() {
        TagColorPreset.entries.forEach {
            assertTrue(it.name, contrast(it.lightArgb, 0xFFFFFF) >= 4.5)
            assertTrue(it.name, contrast(it.darkArgb, 0x000000) >= 4.5)
        }
    }

    private fun contrast(a: Int, b: Int): Double {
        val la = luminance(a)
        val lb = luminance(b)
        return (max(la, lb) + 0.05) / (min(la, lb) + 0.05)
    }

    private fun luminance(rgb: Int): Double {
        fun channel(shift: Int): Double {
            val c = ((rgb shr shift) and 0xFF) / 255.0
            return if (c <= 0.03928) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * channel(16) + 0.7152 * channel(8) + 0.0722 * channel(0)
    }
}
