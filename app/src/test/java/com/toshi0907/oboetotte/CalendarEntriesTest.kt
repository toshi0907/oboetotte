package com.toshi0907.oboetotte

import com.toshi0907.oboetotte.data.Task
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Test

class CalendarEntriesTest {
    private val zone = ZoneId.of("Asia/Tokyo")
    private val today = LocalDate.of(2026, 12, 1)
    private val dueAt = today.atTime(9, 0).atZone(zone).toInstant().toEpochMilli()
    private val tasks = listOf(
        Task(id = 1, title = "毎日", dueAt = dueAt, repeatRule = RepeatRule.DAILY),
        Task(id = 2, title = "単発", dueAt = dueAt)
    )

    private fun entries(includeProjected: Boolean) = buildCalendarEntries(
        tasks, today, today.plusDays(2), today, zone, includeProjected = includeProjected
    ).mapValues { (_, list) -> list.map { it.task.id to it.isProjected } }

    @Test
    fun includeProjected_addsFutureOccurrences() {
        assertEquals(
            mapOf(
                today to listOf(1L to false, 2L to false),
                today.plusDays(1) to listOf(1L to true),
                today.plusDays(2) to listOf(1L to true)
            ),
            entries(includeProjected = true)
        )
    }

    @Test
    fun excludeProjected_keepsCurrentOccurrenceOnly() {
        assertEquals(
            mapOf(today to listOf(1L to false, 2L to false)),
            entries(includeProjected = false)
        )
    }
}
