package com.toshi0907.oboetotte

import com.toshi0907.oboetotte.data.Task
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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
    fun customDates_replacesOldDate() {
        assertEquals(
            "2026-12-02,2026-12-05",
            rescheduledRepeatDates("2026-12-01,2026-12-05", due, millis(LocalDateTime.of(2026, 12, 2, 9, 30)), zone)
        )
    }

    @Test
    fun customDates_mergesWithExistingDate() {
        assertEquals(
            "2026-12-08",
            rescheduledRepeatDates("2026-12-01,2026-12-08", due, millis(LocalDateTime.of(2026, 12, 8, 9, 30)), zone)
        )
    }

    @Test
    fun task_customDatesUpdatedOnlyForCustomRule() {
        val custom = Task(title = "a", dueAt = due, repeatRule = RepeatRule.CUSTOM_DATES, repeatDates = "2026-12-01")
        assertEquals("2026-12-02", custom.rescheduled(RescheduleOption.ONE_DAY, zone)?.repeatDates)
        val daily = Task(title = "b", dueAt = due, repeatRule = RepeatRule.DAILY)
        assertNull(daily.rescheduled(RescheduleOption.ONE_DAY, zone)?.repeatDates)
    }

    @Test
    fun task_withoutDueAt_isNull() {
        assertNull(Task(title = "c").rescheduled(RescheduleOption.ONE_DAY, zone))
    }
}
