package com.toshi0907.oboetotte

import com.toshi0907.oboetotte.data.Task
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Test

class PostponeCountTest {
    private val task = Task(id = 1, title = "t", dueAt = 1_000L, postponeCount = 2)

    @Test
    fun later_increments() {
        assertEquals(3, task.postponeCountAfterDueChange(2_000L))
    }

    @Test
    fun earlierOrSame_doesNotIncrement() {
        assertEquals(2, task.postponeCountAfterDueChange(500L))
        assertEquals(2, task.postponeCountAfterDueChange(1_000L))
    }

    @Test
    fun addingOrRemovingDue_doesNotIncrement() {
        assertEquals(2, task.copy(dueAt = null).postponeCountAfterDueChange(2_000L))
        assertEquals(2, task.postponeCountAfterDueChange(null))
    }

    @Test
    fun doneTask_doesNotIncrement() {
        assertEquals(2, task.copy(isDone = true).postponeCountAfterDueChange(2_000L))
    }

    @Test
    fun label_hiddenWhenZero() {
        assertNull(task.copy(postponeCount = 0).postponeCountLabel())
        assertEquals("↷2", task.postponeCountLabel())
        assertNull(task.copy(dueAt = null).postponeCountLabel())
    }

    @Test
    fun highlight_atOrAboveThreshold() {
        assertFalse(task.isPostponeHighlighted(3))
        assertTrue(task.isPostponeHighlighted(2))
        assertTrue(task.isPostponeHighlighted(1))
        assertFalse(task.copy(postponeCount = 0).isPostponeHighlighted(1))
    }

    @Test
    fun maxValue_doesNotOverflow() {
        assertEquals(Int.MAX_VALUE, task.copy(postponeCount = Int.MAX_VALUE).postponeCountAfterDueChange(2_000L))
    }

    @Test
    fun customDates_countsOnlySameDayLaterTime() {
        val zone = ZoneId.of("Asia/Tokyo")
        fun millis(dt: LocalDateTime) = dt.atZone(zone).toInstant().toEpochMilli()
        val nine = millis(LocalDateTime.of(2026, 12, 12, 9, 0))
        val ten = millis(LocalDateTime.of(2026, 12, 12, 10, 0))
        val nextDate = millis(LocalDateTime.of(2026, 12, 20, 9, 0))
        assertTrue(isPostponeCountedForEdit(nine, ten, RepeatRule.CUSTOM_DATES, zone))
        assertFalse(isPostponeCountedForEdit(nine, nextDate, RepeatRule.CUSTOM_DATES, zone))
        assertTrue(isPostponeCountedForEdit(nine, nextDate, RepeatRule.DAILY, zone))
        assertTrue(isPostponeCountedForEdit(nine, nextDate, null, zone))
    }
}
