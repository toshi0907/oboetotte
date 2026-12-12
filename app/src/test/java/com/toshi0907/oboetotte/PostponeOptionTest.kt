package com.toshi0907.oboetotte

import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PostponeOptionTest {
    private val zone = ZoneId.of("Asia/Tokyo")
    private fun millis(dt: LocalDateTime) = dt.atZone(zone).toInstant().toEpochMilli()
    private val presets = mapOf(DueTimeSlot.MORNING to 7 * 60, DueTimeSlot.NIGHT to 21 * 60 + 30)

    @Test
    fun tonight_usesNightPresetOfToday() {
        val now = millis(LocalDateTime.of(2026, 12, 12, 10, 0))
        assertEquals(
            millis(LocalDateTime.of(2026, 12, 12, 21, 30)),
            PostponeOption.TONIGHT.targetAt(now, presets, zone = zone)
        )
    }

    @Test
    fun tonight_nullAfterNightTime() {
        val now = millis(LocalDateTime.of(2026, 12, 12, 21, 30))
        assertNull(PostponeOption.TONIGHT.targetAt(now, presets, zone = zone))
    }

    @Test
    fun tomorrowMorning_usesMorningPresetOfNextDay() {
        val now = millis(LocalDateTime.of(2026, 12, 31, 23, 50))
        assertEquals(
            millis(LocalDateTime.of(2027, 1, 1, 7, 0)),
            PostponeOption.TOMORROW_MORNING.targetAt(now, presets, zone = zone)
        )
    }

    @Test
    fun missingPreset_fallsBackToDefault() {
        val now = millis(LocalDateTime.of(2026, 12, 12, 10, 0))
        assertEquals(
            millis(LocalDateTime.of(2026, 12, 12, 20, 0)),
            PostponeOption.TONIGHT.targetAt(now, emptyMap(), zone = zone)
        )
    }

    @Test
    fun nullWhenNotLaterThanCurrentDue() {
        val now = millis(LocalDateTime.of(2026, 12, 12, 10, 0))
        val dueNextWeek = millis(LocalDateTime.of(2026, 12, 19, 10, 0))
        assertNull(PostponeOption.TOMORROW_MORNING.targetAt(now, presets, dueNextWeek, zone))
        val dueTonight = millis(LocalDateTime.of(2026, 12, 12, 21, 30))
        assertNull(PostponeOption.TONIGHT.targetAt(now, presets, dueTonight, zone))
        val overdue = millis(LocalDateTime.of(2026, 12, 11, 9, 0))
        assertEquals(
            millis(LocalDateTime.of(2026, 12, 12, 21, 30)),
            PostponeOption.TONIGHT.targetAt(now, presets, overdue, zone)
        )
    }
}
