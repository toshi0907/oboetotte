package com.toshi0907.oboetotte.review

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.DayOfWeek
import java.time.ZoneId
import java.time.ZonedDateTime

class NoDueReviewSchedulerTest {
    private val zone = ZoneId.of("Asia/Tokyo")

    private fun at(year: Int, month: Int, day: Int, hour: Int, minute: Int, second: Int = 0) =
        ZonedDateTime.of(year, month, day, hour, minute, second, 0, zone)

    @Test
    fun sameDayBeforeTime_returnsToday() {
        // 2026-12-13は日曜日
        val now = at(2026, 12, 13, 19, 59)
        assertEquals(at(2026, 12, 13, 20, 0), NoDueReviewScheduler.nextTriggerAt(now, DayOfWeek.SUNDAY, 20, 0))
    }

    @Test
    fun sameDayExactTime_returnsNextWeek() {
        val now = at(2026, 12, 13, 20, 0)
        assertEquals(at(2026, 12, 20, 20, 0), NoDueReviewScheduler.nextTriggerAt(now, DayOfWeek.SUNDAY, 20, 0))
    }

    @Test
    fun sameDayAfterTime_returnsNextWeek() {
        val now = at(2026, 12, 13, 20, 0, 30)
        assertEquals(at(2026, 12, 20, 20, 0), NoDueReviewScheduler.nextTriggerAt(now, DayOfWeek.SUNDAY, 20, 0))
    }

    @Test
    fun otherDay_returnsUpcomingDay() {
        val now = at(2026, 12, 13, 21, 0)
        assertEquals(at(2026, 12, 16, 8, 30), NoDueReviewScheduler.nextTriggerAt(now, DayOfWeek.WEDNESDAY, 8, 30))
    }

    @Test
    fun earlierWeekday_wrapsToNextWeek() {
        // 2026-12-16(水)から見た次の月曜
        val now = at(2026, 12, 16, 9, 0)
        assertEquals(at(2026, 12, 21, 7, 0), NoDueReviewScheduler.nextTriggerAt(now, DayOfWeek.MONDAY, 7, 0))
    }
}
