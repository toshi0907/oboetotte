package com.toshi0907.oboetotte.review

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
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

    @Test
    fun dstGapWeek_doesNotCarryAdjustedTimeIntoNextWeek() {
        // America/New_Yorkでは2027-03-14(日)の02:30が夏時間開始で存在しない(03:30に補正される)。
        val ny = ZoneId.of("America/New_York")
        val now = ZonedDateTime.of(2027, 3, 14, 4, 0, 0, 0, ny)
        assertEquals(
            ZonedDateTime.of(2027, 3, 21, 2, 30, 0, 0, ny),
            NoDueReviewScheduler.nextTriggerAt(now, DayOfWeek.SUNDAY, 2, 30)
        )
    }

    @Test
    fun isHandled_noStoredTime_isFalse() {
        assertFalse(NoDueReviewScheduler.isHandled(null, 1_000L))
    }

    @Test
    fun isHandled_storedTimeReached_isFalse() {
        // 正規の発火(予約時刻ちょうど・以降)は未処理の回として通知する。
        assertFalse(NoDueReviewScheduler.isHandled(1_000L, 1_000L))
        assertFalse(NoDueReviewScheduler.isHandled(1_000L, 5_000L))
    }

    @Test
    fun isHandled_storedTimeInFuture_isTrue() {
        // 先行する発火が翌週分を確保済みの状態で届いた発火(起動時の即時配信と競合した場合など)は重複として扱う。
        assertTrue(NoDueReviewScheduler.isHandled(10_000L, 5_000L))
    }
}
