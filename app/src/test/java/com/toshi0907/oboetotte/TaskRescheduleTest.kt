package com.toshi0907.oboetotte

import com.toshi0907.oboetotte.data.Task
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TaskRescheduleTest {
    private val zone = ZoneId.of("Asia/Tokyo")
    private fun millis(dt: LocalDateTime) = dt.atZone(zone).toInstant().toEpochMilli()
    private val due = millis(LocalDateTime.of(2026, 12, 1, 9, 30))

    @Test
    fun oneDay_keepsTime() {
        assertEquals(
            millis(LocalDateTime.of(2026, 12, 2, 9, 30)),
            rescheduledDueAt(due, RescheduleOption.ONE_DAY, zone)
        )
    }

    @Test
    fun oneWeek_keepsTime() {
        assertEquals(
            millis(LocalDateTime.of(2026, 12, 8, 9, 30)),
            rescheduledDueAt(due, RescheduleOption.ONE_WEEK, zone)
        )
    }

    @Test
    fun oneMonth_keepsTime() {
        assertEquals(
            millis(LocalDateTime.of(2027, 1, 1, 9, 30)),
            rescheduledDueAt(due, RescheduleOption.ONE_MONTH, zone)
        )
    }

    @Test
    fun oneMonth_clampsToEndOfMonth() {
        assertEquals(
            millis(LocalDateTime.of(2027, 2, 28, 23, 0)),
            rescheduledDueAt(millis(LocalDateTime.of(2027, 1, 31, 23, 0)), RescheduleOption.ONE_MONTH, zone)
        )
    }

    @Test
    fun task_customDates_isNotReschedulable() {
        val custom = Task(title = "a", dueAt = due, repeatRule = RepeatRule.CUSTOM_DATES, repeatDates = "2026-12-01")
        assertFalse(custom.canReschedule())
        assertNull(custom.rescheduled(RescheduleOption.ONE_DAY, zone))
    }

    @Test
    fun task_repeating_onlyDueAtChanges() {
        val daily = Task(title = "b", dueAt = due, repeatRule = RepeatRule.DAILY)
        assertTrue(daily.canReschedule())
        assertEquals(
            daily.copy(dueAt = millis(LocalDateTime.of(2026, 12, 2, 9, 30))),
            daily.rescheduled(RescheduleOption.ONE_DAY, zone)
        )
    }

    @Test
    fun task_withoutDueAt_isNull() {
        assertNull(Task(title = "c").rescheduled(RescheduleOption.ONE_DAY, zone))
    }
}
